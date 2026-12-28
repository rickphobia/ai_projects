package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.session.writeSafely
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

/**
 * One question of the student's own, asked at [timestamp] from the pad's Question [questionId],
 * from the Document's page [pageNumber], or about an AI panel item [about]. Its [picture] is
 * missing on a tablet it wasn't asked on.
 */
data class Ask(
    val timestamp: Long,
    val questionId: Int?,
    val pageNumber: Int?,
    override val picture: ReplyFile?,
    override val size: PngSize?,
    val about: ItemAbout? = null,
) : Arrived {
    override val words: String? get() = null
}

/**
 * What the student asked about the Document at [pdf], from the markers in its pad's `sent` folder. The
 * pictures to show are kept in [pictures], a folder of the app's own: the study chat has the ink.
 */
class Asks(
    pdf: Path,
    private val pictures: Path,
    private val unreadable: (Path, IOException) -> Unit = { _, _ -> },
) {
    private val sent = ScratchStore(pdf).folder.resolve("sent")

    // A marker never changes, so each is read once. Null: it is no Ask.
    private var markers = emptyMap<String, MarkerKind?>()
    private var sizes = emptyMap<ReplyFile, PngSize?>()

    /** Every Ask, oldest first. Call it off the main thread. */
    @Synchronized
    @Throws(IOException::class)
    fun look(): List<Ask> {
        markers = names().associateWith { if (it in markers) markers[it] else read(it) }
        val found = markers.values.filterNotNull()
        val files = found.associateWith { arrivedFile(pictureFile(it.timestamp)) }
        sizes = files.values.filterNotNull().associateWith { if (it in sizes) sizes[it] else size(it) }
        return found
            .map { Ask(it.timestamp, it.questionId, it.pageNumber, files[it], sizes[files[it]], it.about) }
            .sortedBy { it.timestamp }
    }

    /** Keeps the [png] to show for the Ask of [timestamp], and lets go of those far back. */
    @Throws(IOException::class)
    fun keep(
        timestamp: Long,
        png: ByteArray,
    ) {
        Files.createDirectories(pictures)
        writeSafely(pictureFile(timestamp), png)
        val kept = Files.newDirectoryStream(pictures, "*$PICTURE").use { it.toList() }
        kept
            .sortedByDescending {
                it.fileName
                    .toString()
                    .removeSuffix(PICTURE)
                    .toLongOrNull()
            }.drop(PICTURES_KEPT)
            .forEach(Files::deleteIfExists)
    }

    private fun names(): List<String> {
        if (!Files.isDirectory(sent, NOFOLLOW_LINKS)) return emptyList()
        return Files.newDirectoryStream(sent, "*.json").use { files ->
            files.map { it.fileName.toString() }.filter(MARKER_NAME::matches)
        }
    }

    private fun read(name: String): MarkerKind? =
        try {
            // The name says when: it is what the marker goes by.
            val timestamp = name.substringAfter('-').removeSuffix(".json").toLong()
            readMarkerKind(sent.resolve(name)).takeIf { it.kind == ASK_KIND }?.copy(timestamp = timestamp)
        } catch (e: IOException) {
            unreadable(sent.resolve(name), e)
            null
        }

    private fun size(file: ReplyFile): PngSize? =
        try {
            file.pngSize()
        } catch (e: IOException) {
            unreadable(file.path, e)
            null
        }

    private fun pictureFile(timestamp: Long) = pictures.resolve("$timestamp$PICTURE")

    companion object {
        const val FOLDER = "you-asked"

        /** So many of one Document's pictures stay. An older Ask shows without. */
        const val PICTURES_KEPT = 100

        // A Send's or a page Ask's. At most 18 digits, which fit a Long.
        private val MARKER_NAME = Regex("""(?:[1-9]\d{0,8}|$ASK_KIND)-\d{1,18}\.json""")
    }
}

/** What a marker of any kind tells about itself. The first ones had no kind and meant Done. */
@Serializable
internal data class MarkerKind(
    val kind: String = "done",
    val timestamp: Long = 0,
    val questionId: Int? = null,
    val pageNumber: Int? = null,
    val about: ItemAbout? = null,
    val unfinished: Boolean = false,
)

/** @throws IOException also when the file is no marker. */
internal fun readMarkerKind(file: Path): MarkerKind =
    try {
        kindJson.decodeFromString<MarkerKind>(readText(file))
    } catch (e: IllegalArgumentException) {
        throw IOException("${file.fileName} is no marker", e)
    }

private val kindJson = Json { ignoreUnknownKeys = true }
