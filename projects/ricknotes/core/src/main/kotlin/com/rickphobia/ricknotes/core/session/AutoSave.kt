package com.rickphobia.ricknotes.core.session

import java.io.IOException
import java.nio.file.Path

enum class SaveStatus {
    /** Every change is in the file. */
    SAVED,

    /** There are changes a save is scheduled for. */
    PENDING,

    /** The last save failed: changes are only in memory until a retry succeeds. Shown as "Not saved". */
    FAILED,
}

/** A save that didn't reach the file; the old file is untouched and the changes are kept. */
class InkSaveFailed(
    val fileName: String,
    cause: Throwable,
) : Exception("couldn't save $fileName: ${cause.message}", cause)

/**
 * What the session reports as it saves, for the screen and the log. Called on whichever thread
 * saved; [statusChanged] is called with the session's lock held, so statuses arrive in order and it
 * must not call back into the session.
 */
interface SaveListener {
    fun statusChanged(status: SaveStatus) {}

    /** [fileName] couldn't be read on open because of [error], and then it could: nothing is missing. */
    fun readAgain(
        fileName: String,
        error: IOException,
    ) {}

    fun saved(
        fileName: String,
        bytes: Int,
        durationMs: Long,
    ) {}

    fun saveFailed(error: InkSaveFailed) {}

    fun versionFailed(error: VersionFailed) {}

    /** No Version was taken on open because the file is the same as its newest Version. */
    fun versionSkipped(fileName: String) {}

    /**
     * A save found [fileName] changed on disk since the app last read or wrote it, and kept what
     * was there as [conflictCopy] before writing; null when the file had been deleted.
     */
    fun changedOnDisk(
        fileName: String,
        conflictCopy: String?,
    ) {}
}

/** A session that keeps one file saved, as [SharedSessions] needs it to end the session safely. */
interface SavingSession {
    val status: SaveStatus

    /** Saves any changes now. */
    fun saveNow()
}

/**
 * Keeps one file saved for the session that owns it (a Document session's Ink file, a Revision
 * log's `revision_log.json`). It saves when its [SaveSchedule] says (after a pause, or while changes
 * keep coming) or at once on [saveNow], tries a failed save again until it works, and writes through
 * [writeSafely] so a failed save leaves the old file whole. Just before a save overwrites the file,
 * it takes a Version of it if the last one is at least [VERSION_INTERVAL_MS] old. It never writes
 * over a file that changed on disk since the owner read it ([seen]) or since its own last write:
 * a [DiskGuard] keeps that file as a Conflict copy first. A file the owner couldn't read (no
 * [seen]) is read-only and never written.
 *
 * The owner guards its contents with [lock], so changes and saves never interleave, and calls
 * [changed] with it held after each change.
 * [snapshot] is called with [lock] held, so it should only copy; [encode] runs outside it. While [owes], also
 * asked with it held, another change is still to come by itself, so the file doesn't count as saved.
 */
internal class AutoSave<T>(
    private val file: Path,
    seen: SeenFile?,
    private val clock: Clock,
    private val listener: SaveListener,
    private val snapshot: () -> T,
    private val owes: () -> Boolean = { false },
    private val encode: (T) -> ByteArray,
) {
    /** The owner's lock: held for every change to its contents and while [snapshot] runs. */
    val lock = Any()

    private val fileName: String = file.fileName.toString()
    private val versions = VersionStore(file)

    // Held for a whole save, so two saves never write the temporary file at once.
    private val writing = Any()
    private var revision = 0L
    private var savedRevision = 0L

    // Guarded by [lock].
    private val schedule = SaveSchedule(clock, ::save)
    private var currentStatus = SaveStatus.SAVED
    private val waiting = mutableListOf<() -> Unit>()

    // Starts at open, whether or not there was a file to take a Version of. Guarded by [writing].
    private var lastVersionMs = clock.nowMs()

    // Null for a read-only file.
    private val disk = seen?.let { DiskGuard(file, it) }

    /** The names of the Conflict copies kept by saves, oldest first. */
    val conflictCopiesKept: List<String> get() = disk?.copiesKept.orEmpty()

    val status: SaveStatus get() = synchronized(lock) { currentStatus }

    /**
     * Takes a Version of the file as it is on disk, for when it opens. Does nothing if there is no
     * file, and tells the listener it skipped one if the file is the same as the newest Version; a
     * failure is reported to the listener and must not stop the file opening.
     */
    fun takeVersion() {
        if (tryVersion { versions.takeUnlessSame(clock.nowMs()) } == true) listener.versionSkipped(fileName)
    }

    /**
     * Runs [replace], which puts another file in place of the file and returns it as now seen,
     * between saves, so the next save doesn't take it for a change made by the sync app. [replace]
     * may take [lock], so don't call this with [lock] held.
     */
    fun replaceFile(replace: () -> SeenFile) {
        synchronized(writing) {
            val now = replace()
            disk?.replaced(now)
        }
    }

    /** Call with [lock] held, after the owner's contents changed: schedules a save. */
    fun changed() {
        revision++
        schedule.changed()
        if (currentStatus != SaveStatus.FAILED) setStatus(SaveStatus.PENDING)
    }

    /** Runs [action] once every change made so far is in the file: now, or on the thread that saves it. */
    fun whenSaved(action: () -> Unit) {
        synchronized(lock) {
            if (savedRevision != revision) {
                waiting.add(action)
                return
            }
        }
        action()
    }

    /** As [saveNow], without waiting here. */
    fun saveSoon() {
        clock.schedule(0, ::save)
    }

    /** Saves any changes now, for when the app goes to the background or the file closes. */
    fun saveNow() = save()

    private fun save() {
        val disk = disk ?: return
        synchronized(writing) {
            val changes =
                synchronized(lock) {
                    schedule.started()
                    if (revision == savedRevision) null else snapshot() to revision
                }
            changes?.let { (contents, savingRevision) -> write(contents, savingRevision, disk) }
        }
    }

    // Catches every Throwable, Errors too: the contents stay in memory, so showing "Not saved" and
    // retrying keeps the ink, while letting an OutOfMemoryError from encoding a big file escape would
    // leave the status at PENDING with no retry, and a force-close would lose the changes.
    @Suppress("TooGenericExceptionCaught")
    private fun write(
        contents: T,
        savingRevision: Long,
        disk: DiskGuard,
    ) {
        val started = clock.nowMs()
        val bytes =
            try {
                val encoded = encode(contents)
                disk.keepChange(started) { copy -> listener.changedOnDisk(fileName, copy) }
                // A failed Version is retried at the next save.
                if (started - lastVersionMs >= VERSION_INTERVAL_MS && takeVersion(started)) lastVersionMs = started
                writeSafely(file, encoded)
                disk.wrote(encoded)
                encoded
            } catch (e: Throwable) {
                synchronized(lock) {
                    schedule.failed()
                    setStatus(SaveStatus.FAILED)
                }
                listener.saveFailed(InkSaveFailed(fileName, e))
                return
            }
        val ready =
            synchronized(lock) {
                savedRevision = savingRevision
                val isWhole = savedRevision == revision
                setStatus(if (isWhole && !owes()) SaveStatus.SAVED else SaveStatus.PENDING)
                if (isWhole) waiting.toList().also { waiting.clear() } else emptyList()
            }
        listener.saved(fileName, bytes.size, clock.nowMs() - started)
        ready.forEach { it() }
    }

    // True if the Version was taken; a failure is reported and must not stop the file opening or saving.
    private fun takeVersion(nowMs: Long): Boolean = tryVersion { versions.take(nowMs) } != null

    // The result of [attempt], or null after reporting its failure to the listener. A Version is a
    // spare copy, so any Exception from it is reported and the save goes on.
    @Suppress("TooGenericExceptionCaught")
    private fun <R : Any> tryVersion(attempt: () -> R): R? =
        try {
            attempt()
        } catch (e: Exception) {
            listener.versionFailed(VersionFailed(fileName, e))
            null
        }

    // Call with [lock] held.
    private fun setStatus(status: SaveStatus) {
        if (status == currentStatus) return
        currentStatus = status
        listener.statusChanged(status)
    }

    companion object {
        const val SAVE_DELAY_MS = SaveSchedule.SAVE_DELAY_MS
        const val RETRY_DELAY_MS = SaveSchedule.RETRY_DELAY_MS

        /** While changing, a Version is taken at most this often. */
        const val VERSION_INTERVAL_MS = 15 * 60_000L
    }
}
