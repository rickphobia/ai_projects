package com.rickphobia.ricknotes.core.revisionlog

import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.AutoSave
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.FolderListing
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.SaveListener
import com.rickphobia.ricknotes.core.session.SaveStatus
import com.rickphobia.ricknotes.core.session.SavingSession
import com.rickphobia.ricknotes.core.session.SeenFile
import com.rickphobia.ricknotes.core.session.scanOr
import com.rickphobia.ricknotes.core.session.writeSafely
import com.rickphobia.ricknotes.core.studyfolder.renamedPath
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * One Course folder's Revision log: the seam the screens talk to (spec, "Revision log seam"). It
 * lives in the hidden [FOLDER] inside the Course folder: [LOG_FILE], the source of truth, and two
 * Snips per Entry. The log is saved like an Ink file, through an [AutoSave]: safely,
 * [SAVE_DELAY_MS] after the last change, or sooner while more keep coming, with a Version on open and at
 * most every [VERSION_INTERVAL_MS] while changing (decision 0007). It may be called from any
 * thread; the app keeps one per Course folder while a screen uses it, so the log is read again
 * after the sync app had a chance to bring down a newer one. A save that finds the log changed on
 * disk since it was read keeps that file as a Conflict copy and writes this session's log.
 *
 * It is the one seam for every change to a log, so its operations stay together even past
 * detekt's function count.
 */
@Suppress("TooManyFunctions")
class RevisionLogSession private constructor(
    private val folder: Path,
    private val clock: Clock,
    private val zone: ZoneId,
    listener: SaveListener,
    loaded: Loaded,
) : SavingSession {
    /** Why the log couldn't be read, when it couldn't: it is then open read-only and never written. */
    val damaged: RevisionLogDamaged? = loaded.damaged

    private val conflictCopiesOnOpen = loaded.conflictCopies

    val readOnly: Boolean = damaged != null

    private val all = loaded.log.entries.toMutableList()

    // Red stroke IDs of deleted Entries, by Document path: they stay logged, so their red ink doesn't come back.
    private val deleted = loaded.log.deletedRedStrokes.mapValuesTo(mutableMapOf()) { it.value.toMutableSet() }
    private val saving =
        AutoSave(
            folder.resolve(LOG_FILE),
            loaded.seen,
            clock,
            listener,
            snapshot = { RevisionLog(all.toList(), deletedRedStrokes) },
        ) { RevisionLogCodec.encode(it).toByteArray(Charsets.UTF_8) }
    private val lock = saving.lock

    /** Every Entry, oldest first. */
    val entries: List<Entry> get() = synchronized(lock) { all.toList() }

    /** The red stroke IDs of deleted Entries, by the path of the Document they came from. */
    val deletedRedStrokes: Map<String, Set<StrokeId>>
        get() = synchronized(lock) { deleted.mapValues { it.value.toSet() } }

    /**
     * The Conflict copies of the log, by file name: the sync app's found on open, then any a save
     * kept because the log changed on disk. Only warned about, never merged.
     */
    val conflictCopies: List<String> get() = conflictCopiesOnOpen + saving.conflictCopiesKept

    override val status: SaveStatus get() = saving.status

    /**
     * Adds an Entry of [kind] from [source], first due [ReviewSchedule.FIRST_GAP_DAYS] days from today. Its
     * [snips] are written before the Entry is, so the log never names a Snip that isn't there.
     * [redStrokeIds] are the red strokes it came from and [box] the Red mark's box, if any.
     * Writes files: call it off the main thread.
     *
     * @throws SnipSaveFailed if a Snip can't be written; no Entry is added.
     */
    fun addEntry(
        kind: EntryKind,
        source: EntrySource,
        snips: Snips,
        redStrokeIds: List<StrokeId> = emptyList(),
        box: PageRect? = null,
    ): Entry {
        check(!readOnly) { "$LOG_FILE in ${folder.parent.fileName} is open read-only" }
        val now = clock.nowMs()
        val entry =
            Entry(
                id = EntryId(UUID.randomUUID().toString()),
                kind = kind,
                source = source,
                addedAtMs = now,
                schedule = ReviewSchedule.first(dayIn(zone, now)),
                redStrokeIds = redStrokeIds,
                box = box,
            )
        writeSnip(frontSnip(entry), snips.front)
        writeSnip(backSnip(entry), snips.back)
        synchronized(lock) {
            all.add(entry)
            saving.changed()
        }
        return entry
    }

    /**
     * Sets the [category] (Mistakes only; null for none) and the one-line [why] of Entry [id]. A
     * blank [why] is none.
     *
     * @throws IllegalArgumentException if there is no such Entry, or [category] is given for a Key point.
     */
    fun edit(
        id: EntryId,
        category: MistakeCategory?,
        why: String?,
    ) {
        check(!readOnly) { "$LOG_FILE in ${folder.parent.fileName} is open read-only" }
        synchronized(lock) {
            val index = all.indexOfFirst { it.id == id }
            require(index >= 0) { "no Entry ${id.value}" }
            all[index] = all[index].copy(category = category, why = why?.trim()?.takeIf { it.isNotEmpty() })
            saving.changed()
        }
    }

    /**
     * Deletes Entry [id] from the log. Its Snips stay on disk: a Version of the log restored later
     * still names them. Its red stroke IDs stay too, so its red ink isn't offered as a Red mark again.
     *
     * @throws IllegalArgumentException if there is no such Entry.
     */
    fun delete(id: EntryId) {
        check(!readOnly) { "$LOG_FILE in ${folder.parent.fileName} is open read-only" }
        synchronized(lock) {
            val entry = requireNotNull(all.firstOrNull { it.id == id }) { "no Entry ${id.value}" }
            all.remove(entry)
            if (entry.redStrokeIds.isNotEmpty()) {
                deleted.getOrPut(entry.source.documentPath) { mutableSetOf() }.addAll(entry.redStrokeIds)
            }
            saving.changed()
        }
    }

    /**
     * Rates Entry [id] with [grade] in Review: keeps the rating and moves its due date as
     * [ReviewSchedule] says. Saved like any change.
     *
     * @throws IllegalArgumentException if there is no such Entry.
     */
    fun rate(
        id: EntryId,
        grade: Grade,
    ): Entry {
        check(!readOnly) { "$LOG_FILE in ${folder.parent.fileName} is open read-only" }
        val now = clock.nowMs()
        synchronized(lock) {
            val index = all.indexOfFirst { it.id == id }
            require(index >= 0) { "no Entry ${id.value}" }
            val entry = all[index]
            all[index] =
                entry.copy(
                    schedule = ReviewSchedule.after(entry.schedule, grade, dayIn(zone, now)),
                    ratings = entry.ratings + Rating(now, grade),
                )
            saving.changed()
            return all[index]
        }
    }

    /**
     * Keeps a Redo of Mistake [id]: its [strokes], written now. Saved like any change.
     *
     * @throws IllegalArgumentException if there is no such Entry, it is a Key point, or [strokes] is empty.
     */
    fun addRedo(
        id: EntryId,
        strokes: List<Stroke>,
    ): Entry {
        check(!readOnly) { "$LOG_FILE in ${folder.parent.fileName} is open read-only" }
        val redo = Redo(clock.nowMs(), strokes)
        synchronized(lock) {
            val index = all.indexOfFirst { it.id == id }
            require(index >= 0) { "no Entry ${id.value}" }
            all[index] = all[index].copy(redos = all[index].redos + redo)
            saving.changed()
            return all[index]
        }
    }

    /**
     * The Document or folder at tree path [from] was renamed or moved to [to]: its Entries, and the
     * red stroke IDs of its deleted ones, follow it. Saved like any change. Returns how many
     * Entries changed.
     */
    fun renamed(
        from: String,
        to: String,
    ): Int {
        check(!readOnly) { "$LOG_FILE in ${folder.parent.fileName} is open read-only" }
        synchronized(lock) {
            var carried = 0
            all.replaceAll { entry ->
                val moved = renamedPath(entry.source.documentPath, from, to) ?: return@replaceAll entry
                carried++
                entry.copy(source = entry.source.copy(documentPath = moved))
            }
            val deletedMoved = deleted.keys.mapNotNull { path -> renamedPath(path, from, to)?.let { path to it } }
            for ((path, moved) in deletedMoved) {
                deleted.remove(path)?.let { deleted.getOrPut(moved) { mutableSetOf() }.addAll(it) }
            }
            if (carried > 0 || deletedMoved.isNotEmpty()) saving.changed()
            return carried
        }
    }

    /** The Entries due today or earlier in the tablet's time zone: oldest due first, then oldest added. */
    fun due(): List<Entry> {
        val today = dayIn(zone, clock.nowMs())
        return entries
            .filter { !it.schedule.dueDate.isAfter(today) }
            .sortedWith(compareBy({ it.schedule.dueDate }, { it.addedAtMs }))
    }

    /** The Entries newest first, only those of [kind] when it is given. */
    fun newestFirst(kind: EntryKind?): List<Entry> =
        entries.filter { kind == null || it.kind == kind }.sortedByDescending { it.addedAtMs }

    /** The PNG of [entry]'s area without ink. */
    fun frontSnip(entry: Entry): Path = folder.resolve("${entry.id.value}$FRONT_SUFFIX")

    /** The PNG of [entry]'s area with ink. */
    fun backSnip(entry: Entry): Path = folder.resolve("${entry.id.value}$BACK_SUFFIX")

    /** Saves any changes now, for when the app goes to the background. */
    override fun saveNow() = saving.saveNow()

    // What open found on disk.
    private class Loaded(
        val log: RevisionLog,
        val damaged: RevisionLogDamaged?,
        val conflictCopies: List<String>,
        // Null when the log couldn't be read: it is then never written.
        val seen: SeenFile?,
    )

    companion object {
        /** The hidden-from-the-tree folder inside a Course folder that holds its Revision log. */
        const val FOLDER = "_revision_log"
        const val LOG_FILE = "revision_log.json"
        private const val FRONT_SUFFIX = ".front.png"
        private const val BACK_SUFFIX = ".back.png"

        const val SAVE_DELAY_MS = AutoSave.SAVE_DELAY_MS
        const val RETRY_DELAY_MS = AutoSave.RETRY_DELAY_MS
        const val VERSION_INTERVAL_MS = AutoSave.VERSION_INTERVAL_MS

        /**
         * Opens the Revision log of [courseFolder]; "today" is the date in [zone]. A missing log
         * starts empty; an unreadable one opens read-only and is never written.
         */
        fun open(
            courseFolder: Path,
            clock: Clock,
            zone: ZoneId,
            listener: SaveListener = object : SaveListener {},
        ): RevisionLogSession = open(courseFolder, clock, zone, listener, FolderListing.DISK)

        internal fun open(
            courseFolder: Path,
            clock: Clock,
            zone: ZoneId,
            listener: SaveListener,
            listing: FolderListing,
        ): RevisionLogSession {
            val folder = courseFolder.resolve(FOLDER)
            var conflicts = emptyList<String>()
            val contents =
                try {
                    conflicts = conflictCopiesIn(folder, listing)
                    read(folder.resolve(LOG_FILE)) { listener.readAgain(LOG_FILE, it) }
                } catch (e: RevisionLogDamaged) {
                    // No Version of a damaged file: it would push a good Version out of the newest 10.
                    // A folder that can't be listed is never written either: a save could skip a Conflict copy.
                    return RevisionLogSession(
                        folder,
                        clock,
                        zone,
                        listener,
                        Loaded(RevisionLog(emptyList()), e, conflicts, seen = null),
                    )
                }
            return RevisionLogSession(
                folder,
                clock,
                zone,
                listener,
                Loaded(contents.log ?: RevisionLog(emptyList()), null, conflicts, contents.seen),
            ).also {
                if (contents.log != null) it.saving.takeVersion()
            }
        }

        /*
         * FolderSync's exact Conflict copy naming isn't documented, so any visible file other than
         * the log whose name starts with the log's own name counts: "revision_log (1).json",
         * "revision_log.json.conflict" and the like. Hidden files are the app's own temporary files.
         */
        private fun conflictCopiesIn(
            folder: Path,
            listing: FolderListing,
        ): List<String> {
            if (!Files.isDirectory(folder)) return emptyList()
            val stem = LOG_FILE.substringBeforeLast('.')
            return listing.scanOr(folder, ::notListed) { files ->
                files
                    .map { it.fileName.toString() }
                    .filter { it != LOG_FILE && it.startsWith(stem) }
                    .sorted()
                    .toList()
            }
        }

        private fun notListed(cause: Exception) =
            RevisionLogDamaged(LOG_FILE, "can't list its folder for Conflict copies", cause)

        // The log, or null if there is no log yet, and the file as it was read.
        private fun read(
            file: Path,
            readAgain: (IOException) -> Unit,
        ): ReadLog {
            val contents =
                try {
                    SeenFile.read(file, readAgain = readAgain)
                } catch (e: IOException) {
                    throw RevisionLogDamaged(LOG_FILE, "can't read it", e)
                }
            val log = contents.bytes?.let { RevisionLogCodec.decode(String(it, Charsets.UTF_8), LOG_FILE) }
            return ReadLog(log, contents.seen)
        }
    }
}

private class ReadLog(
    val log: RevisionLog?,
    val seen: SeenFile,
)

/** The date at [epochMs] in [zone]. */
private fun dayIn(
    zone: ZoneId,
    epochMs: Long,
): LocalDate = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()

/** Writes the Snip [file], making its folder if needed. */
private fun writeSnip(
    file: Path,
    png: ByteArray,
) {
    try {
        Files.createDirectories(file.parent)
        writeSafely(file, png)
    } catch (e: IOException) {
        throw SnipSaveFailed(file.fileName.toString(), e)
    } catch (e: SecurityException) {
        throw SnipSaveFailed(file.fileName.toString(), e)
    }
}
