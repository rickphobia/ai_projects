package com.rickphobia.ricknotes.core.inkfile

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.Tool
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement

/** Turns an [InkFile] into the JSON text saved beside the PDF, and back. */
object InkFileCodec {
    /**
     * The format this app writes. Raised whenever the layout below changes in a way an older app couldn't
     * read, a new [Tool] or [PageBackground] included, and only once the version on the tablet reads it
     * ([READS_UP_TO]; the README's "A new file format" has the steps). 2 added
     * Pictures; a version 1 file reads as one with none. 3 added Inserted pages, which an older app
     * would save back as PDF pages; a version 1 or 2 file reads as one with none.
     */
    const val FORMAT_VERSION = 3

    /** The newest format this app opens. Raised one release before [FORMAT_VERSION], so going back opens every page. */
    const val READS_UP_TO = 3

    private val json =
        Json {
            prettyPrint = true
            // A newer app may add fields; the format version decides whether we can still read it.
            ignoreUnknownKeys = true
        }

    fun encode(file: InkFile): String =
        json.encodeToString(
            InkFileJson.serializer(),
            InkFileJson(
                formatVersion = FORMAT_VERSION,
                pdfPageCount = file.pdfPageCount,
                pages = file.pages.map { PageJson(it.id.value, it.background?.name?.lowercase()) },
                strokes = file.strokes.map { it.toJson() },
                pictures = file.pictures.map { it.toJson() },
                notebook = file.notebook?.name?.lowercase(),
                hiddenStrokes = file.hiddenStrokes.map { it.value },
                chapters =
                    json.encodeToJsonElement(
                        chapterList,
                        file.chapters.map { ChapterJson(it.name, it.firstPage.value) },
                    ),
            ),
        )

    /**
     * Chapters that can't be used are left out ([InkFile.chaptersIgnored]): the field is optional, so
     * it must never cost the student their ink.
     *
     * @throws InkFileDamaged if [text] isn't an Ink file this version of the app can read.
     */
    fun decode(
        text: String,
        fileName: String,
    ): InkFile =
        try {
            json.decodeFromString(InkFileJson.serializer(), text).toInkFile()
        } catch (e: SerializationException) {
            throw InkFileDamaged(fileName, "not valid Ink file JSON", e)
        } catch (e: IllegalArgumentException) {
            throw InkFileDamaged(fileName, e.message.orEmpty(), e)
        }

    private fun InkFileJson.toInkFile(): InkFile {
        require(formatVersion <= READS_UP_TO) { "format version $formatVersion is newer than this app reads" }
        val inkPages = pages.map { it.toPage() }
        require(inkPages.map { it.id }.toSet().size == inkPages.size) { "a page is listed twice" }
        val pageIds = inkPages.map { it.id }.toSet()
        val inkStrokes =
            strokes.map { stroke ->
                try {
                    stroke.toStroke().also {
                        require(it.pageId in pageIds) { "page ${stroke.page} is not in the page list" }
                    }
                } catch (e: IllegalArgumentException) {
                    throw IllegalArgumentException("stroke ${stroke.id}: ${e.message}", e)
                }
            }
        val inkPictures =
            pictures.map { picture ->
                try {
                    picture.toPicture().also {
                        require(it.pageId in pageIds) { "page ${picture.page} is not in the page list" }
                    }
                } catch (e: IllegalArgumentException) {
                    throw IllegalArgumentException("picture ${picture.id}: ${e.message}", e)
                }
            }
        val notebookValue = notebook?.let { backgroundNamed(it) { "the Notebook has an unknown background \"$it\"" } }
        val hidden = hiddenStrokes.map(::StrokeId).toSet()
        val ink = InkFile(pdfPageCount, inkPages, inkStrokes, inkPictures, notebookValue, hidden)
        return try {
            ink.copy(chapters = chaptersOf(ink))
        } catch (e: IllegalArgumentException) {
            // Also a SerializationException, which quotes the file after its first line: keep that out of the log.
            ink.copy(chaptersIgnored = e.message.orEmpty().substringBefore('\n'))
        }
    }

    private fun InkFileJson.chaptersOf(ink: InkFile): List<Chapter> {
        val starts = json.decodeFromJsonElement(chapterList, chapters).map { Chapter(it.name, PageId(it.firstPage)) }
        if (starts.isEmpty()) return starts
        require(ink.notebook != null) { "only a Notebook can have Chapters" }
        val indices = ink.pages.withIndex().associate { it.value.id to it.index }
        val boundaries =
            starts.map { chapter ->
                requireNotNull(indices[chapter.firstPage]) { "a Chapter starts on an unknown page" }
            }
        require(boundaries.first() == 0 && boundaries.zipWithNext().all { (a, b) -> a < b }) {
            "Chapters must start on the first page and follow page order"
        }
        return starts
    }

    private fun PageJson.toPage(): InkPage {
        val backgroundValue = background?.let { backgroundNamed(it) { "page $id has an unknown background \"$it\"" } }
        return InkPage(PageId(id), backgroundValue)
    }

    private fun backgroundNamed(
        name: String,
        unknown: () -> String,
    ): PageBackground = requireNotNull(PageBackground.entries.firstOrNull { it.name.lowercase() == name }, unknown)

    private fun Picture.toJson() = PictureJson(id.value, pageId.value, imageFile, left, top, widthPt, heightPt)

    private fun PictureJson.toPicture() = Picture(PictureId(id), PageId(page), image, left, top, widthPt, heightPt)

    private fun Stroke.toJson() =
        StrokeJson(
            id = id.value,
            page = pageId.value,
            tool = tool.name.lowercase(),
            colour = "#%08X".format(colourArgb),
            widthPt = widthPt,
            drawnAtMs = drawnAtMs,
            points = PointPacking.pack(points),
        )

    private fun StrokeJson.toStroke(): Stroke {
        val toolValue = Tool.entries.firstOrNull { it.name.lowercase() == tool }
        requireNotNull(toolValue) { "unknown tool \"$tool\"" }
        require(colour.matches(COLOUR)) { "colour \"$colour\" is not #AARRGGBB" }
        return Stroke(
            id = StrokeId(id),
            pageId = PageId(page),
            tool = toolValue,
            colourArgb = colour.substring(1).toLong(HEX).toInt(),
            widthPt = widthPt,
            drawnAtMs = drawnAtMs,
            points = PointPacking.unpack(points),
        )
    }

    private val chapterList = ListSerializer(ChapterJson.serializer())
    private val COLOUR = Regex("#[0-9A-Fa-f]{8}")
    private const val HEX = 16
}

@Serializable
private data class InkFileJson(
    val formatVersion: Int,
    val pdfPageCount: Int,
    val pages: List<PageJson>,
    val strokes: List<StrokeJson>,
    // Absent from format version 1, written before Pictures.
    val pictures: List<PictureJson> = emptyList(),
    // Only on a Notebook. An older app ignores it, so it isn't a format version of its own.
    val notebook: String? = null,
    // Only once a red stroke is hidden as not a mistake; an older app ignores it too.
    val hiddenStrokes: List<String> = emptyList(),
    // A list of [ChapterJson], read on its own so that a bad one doesn't make the whole file unreadable.
    val chapters: JsonElement = JsonArray(emptyList()),
)

// [background] is set only on an Inserted page, and absent before format version 3.
@Serializable
private data class PageJson(
    val id: String,
    val background: String? = null,
)

@Serializable
private data class StrokeJson(
    val id: String,
    val page: String,
    val tool: String,
    val colour: String,
    val widthPt: Float,
    val drawnAtMs: Long,
    val points: String,
)

@Serializable
private data class PictureJson(
    val id: String,
    val page: String,
    val image: String,
    val left: Float,
    val top: Float,
    val widthPt: Float,
    val heightPt: Float,
)

@Serializable
private data class ChapterJson(
    val name: String,
    val firstPage: String,
)
