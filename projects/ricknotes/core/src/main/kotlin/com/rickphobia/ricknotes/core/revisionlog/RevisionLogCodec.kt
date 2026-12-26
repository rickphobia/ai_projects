package com.rickphobia.ricknotes.core.revisionlog

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.inkfile.PointPacking
import com.rickphobia.ricknotes.core.session.PageRect
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** What `revision_log.json` holds: the Entries, and the red stroke IDs of deleted ones by Document path. */
internal data class RevisionLog(
    val entries: List<Entry>,
    val deletedRedStrokes: Map<String, Set<StrokeId>> = emptyMap(),
)

/** Turns a Revision log into the text of `revision_log.json`, and back. */
internal object RevisionLogCodec {
    /**
     * The format this app writes. Raised whenever the layout below changes in a way an older app couldn't
     * read, a new name in one of its lists included, and only once the version on the tablet reads it
     * ([READS_UP_TO]; the README's "A new file format" has the steps).
     */
    const val FORMAT_VERSION = 1

    /** The newest format this app opens. Raised one release before [FORMAT_VERSION], so going back opens the log. */
    const val READS_UP_TO = 1

    private val json =
        Json {
            prettyPrint = true
            // A newer app may add fields; the format version decides whether we can still read it.
            ignoreUnknownKeys = true
        }

    // Reads only the fields this app knows, to tell whether a log holds others.
    private val knownFieldsOnly = Json(json) { ignoreUnknownKeys = false }

    fun encode(log: RevisionLog): String =
        json.encodeToString(
            RevisionLogJson.serializer(),
            RevisionLogJson(
                FORMAT_VERSION,
                log.entries.map { it.toJson() },
                log.deletedRedStrokes.mapValues { (_, ids) -> ids.map { it.value } },
            ),
        )

    /** @throws RevisionLogDamaged if [text] isn't a Revision log this version of the app can read. */
    fun decode(
        text: String,
        fileName: String,
    ): RevisionLog =
        try {
            val log = json.decodeFromString(RevisionLogJson.serializer(), text)
            require(log.formatVersion <= READS_UP_TO) {
                "format version ${log.formatVersion} is newer than this app reads"
            }
            val entries =
                log.entries.map { entry ->
                    try {
                        entry.toEntry()
                    } catch (e: IllegalArgumentException) {
                        throw IllegalArgumentException("Entry ${entry.id}: ${e.message}", e)
                    }
                }
            RevisionLog(entries, log.deletedRedStrokes.mapValues { (_, ids) -> ids.mapTo(mutableSetOf(), ::StrokeId) })
        } catch (e: SerializationException) {
            throw RevisionLogDamaged(fileName, "not valid Revision log JSON", e)
        } catch (e: IllegalArgumentException) {
            throw RevisionLogDamaged(fileName, e.message.orEmpty(), e)
        }

    /**
     * True when [text], a log [decode] reads, holds fields this app doesn't know: encoding it again
     * would drop them. Read without ignoring unknown keys, it can only fail on one.
     */
    @Suppress("SwallowedException")
    fun holdsUnknownFields(text: String): Boolean =
        try {
            knownFieldsOnly.decodeFromString(RevisionLogJson.serializer(), text)
            false
        } catch (e: SerializationException) {
            true
        }

    private fun Entry.toJson() =
        EntryJson(
            id = id.value,
            kind = kind.name.lowercase(),
            document = source.documentPath,
            page = source.pageId.value,
            pageNumber = source.pageNumber,
            area = source.area.let { AreaJson(it.left, it.top, it.right, it.bottom) },
            addedAtMs = addedAtMs,
            dueDate = schedule.dueDate.toString(),
            gapDays = schedule.gapDays,
            category = category?.name?.lowercase(),
            why = why,
            ratings = ratings.map { RatingJson(it.atMs, it.grade.name.lowercase()) },
            redos = redos.map { redo -> RedoJson(redo.atMs, redo.strokes.map { it.toJson() }) },
            redStrokes = redStrokeIds.map { it.value },
            box = box?.let { AreaJson(it.left, it.top, it.right, it.bottom) },
        )

    // No page: every Redo stroke is on Redo.PAGE.
    private fun Stroke.toJson() =
        RedoStrokeJson(
            id = id.value,
            tool = tool.name.lowercase(),
            colour = "#%08X".format(colourArgb),
            widthPt = widthPt,
            drawnAtMs = drawnAtMs,
            points = PointPacking.pack(points),
        )

    private fun RedoStrokeJson.toStroke(): Stroke {
        require(colour.matches(COLOUR)) { "colour \"$colour\" is not #AARRGGBB" }
        return Stroke(
            id = StrokeId(id),
            pageId = Redo.PAGE,
            tool = named(Tool.entries, tool, "tool"),
            colourArgb = colour.substring(1).toLong(HEX).toInt(),
            widthPt = widthPt,
            drawnAtMs = drawnAtMs,
            points = PointPacking.unpack(points),
        )
    }

    private fun EntryJson.toEntry(): Entry =
        Entry(
            id = EntryId(id),
            kind = named(EntryKind.entries, kind, "kind"),
            source =
                EntrySource(
                    document,
                    PageId(page),
                    pageNumber,
                    PageRect(area.left, area.top, area.right, area.bottom),
                ),
            addedAtMs = addedAtMs,
            schedule = Schedule(date(dueDate), gapDays),
            category = category?.let { named(MistakeCategory.entries, it, "category") },
            why = why,
            ratings = ratings.map { Rating(it.atMs, named(Grade.entries, it.grade, "grade")) },
            redos = redos.map { redo -> Redo(redo.atMs, redo.strokes.map { it.toStroke() }) },
            redStrokeIds = redStrokes.map(::StrokeId),
            box = box?.let { PageRect(it.left, it.top, it.right, it.bottom) },
        )

    private fun <E : Enum<E>> named(
        values: List<E>,
        name: String,
        what: String,
    ): E = requireNotNull(values.firstOrNull { it.name.lowercase() == name }) { "unknown $what \"$name\"" }

    private fun date(text: String): LocalDate =
        try {
            LocalDate.parse(text)
        } catch (e: DateTimeParseException) {
            throw IllegalArgumentException("due date \"$text\" is not YYYY-MM-DD", e)
        }

    private val COLOUR = Regex("#[0-9A-Fa-f]{8}")
    private const val HEX = 16
}

@Serializable
private data class RevisionLogJson(
    val formatVersion: Int,
    val entries: List<EntryJson>,
    // Logs from before deletes kept red strokes have none; not written while empty, so the format version stays.
    val deletedRedStrokes: Map<String, List<String>> = emptyMap(),
)

@Serializable
private data class EntryJson(
    val id: String,
    val kind: String,
    val document: String,
    val page: String,
    val pageNumber: Int,
    val area: AreaJson,
    val addedAtMs: Long,
    val dueDate: String,
    val gapDays: Int,
    val category: String? = null,
    val why: String? = null,
    // Logs from before Review have no ratings.
    val ratings: List<RatingJson> = emptyList(),
    // Logs from before Redos have none.
    val redos: List<RedoJson> = emptyList(),
    // Logs from before Red marks have neither. Defaults aren't written, so an Entry without them reads
    // as before and the format version stays.
    val redStrokes: List<String> = emptyList(),
    val box: AreaJson? = null,
)

@Serializable
private data class RedoJson(
    val atMs: Long,
    val strokes: List<RedoStrokeJson>,
)

/** A Redo stroke: an Ink file's stroke without a page, its points packed the same way. */
@Serializable
private data class RedoStrokeJson(
    val id: String,
    val tool: String,
    val colour: String,
    val widthPt: Float,
    val drawnAtMs: Long,
    val points: String,
)

@Serializable
private data class RatingJson(
    val atMs: Long,
    val grade: String,
)

@Serializable
private data class AreaJson(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)
