package com.rickphobia.ricknotes.core.scratch

import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.NotDirectoryException
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes

/**
 * Something the study chat wrote: a [picture], its [words], or both. [size] is null while the picture
 * has no readable header, and [words] while there is no text.
 */
interface Arrived {
    val picture: ReplyFile?
    val size: PngSize?
    val words: String?
}

/** What the study chat wrote under one name, and the oldest time its files have, in ms. */
internal class ArrivedItem(
    val picture: ReplyFile?,
    val size: PngSize?,
    val words: String?,
    val arrivedMs: Long,
    val drawing: ReplyFile? = null,
    val topic: LessonTopic? = null,
    val topicNumbers: List<String> = emptyList(),
)

/**
 * The files the study chat wrote, which reach the tablet two ways: by the folder sync in [synced],
 * where this only ever reads, and straight from the receiver in the app's own folder [received].
 * The same file by both ways is one item. The app's own copy goes once the synced one is all there.
 * [key] tells what a file's name means, or null for a file that is something else.
 */
internal class ArrivedItems<K : Any>(
    private val synced: Path,
    private val received: Path?,
    private val key: (String) -> K?,
    private val unreadable: (ReplyFile, IOException) -> Unit,
) {
    // What the last look read, so a file is only opened again once it changed.
    private var sizes = emptyMap<ReplyFile, PngSize?>()
    private var texts = emptyMap<ReplyFile, String?>()
    private var drawings = emptyMap<ReplyFile, Boolean?>()
    private var topics = emptyMap<ReplyFile, TopicFile?>()

    /** Reads what is new but the pictures themselves. Call it off the main thread. */
    @Synchronized
    @Throws(IOException::class)
    fun look(): Map<K, ArrivedItem> {
        val found = oneOfEach()
        val files = found.map { it.second }
        val pictures = files.filter { it.endsWith(PICTURE) }
        val words = files.filter { it.endsWith(WORDS) }
        sizes = pictures.associateWith { if (it in sizes) sizes[it] else read(it, ReplyFile::pngSize) }
        texts = words.associateWith { if (it in texts) texts[it] else read(it, ReplyFile::words) }
        drawings =
            files
                .filter { it.endsWith(DRAWING) }
                .associateWith { if (it in drawings) drawings[it] else read(it, ReplyFile::isDrawing) }
        topics =
            files
                .filter { it.endsWith(TOPIC) }
                .associateWith { if (it in topics) topics[it] else read(it, ReplyFile::topicFile) }
        // A drawing or topic alone waits for what goes with it. Shown before, it would count as read without its words.
        val items =
            found
                .groupBy({ it.first }, { it.second })
                .filterValues { all -> all.any { !it.endsWith(DRAWING) && !it.endsWith(TOPIC) } }
        return items.mapValues { (_, files) ->
            val picture = files.firstOrNull { it in sizes }
            val meta = files.firstNotNullOfOrNull(topics::get)
            ArrivedItem(
                picture,
                sizes[picture],
                files.firstNotNullOfOrNull(texts::get),
                files.minOf { it.modifiedMs },
                files.firstOrNull { drawings[it] == true },
                meta?.topic,
                meta?.topicNumbers.orEmpty(),
            )
        }
    }

    private fun oneOfEach(): List<Pair<K, ReplyFile>> {
        val bySync = if (isFolder(synced.parent)) filesIn(synced) else emptyMap()
        val direct = received?.let(::filesIn).orEmpty()
        return (bySync.keys + direct.keys).mapNotNull { name ->
            val own = direct[name]
            val file = bySync[name]?.takeIf { own == null || it.isWhole(own.bytes) } ?: own
            if (own != null && file !== own) Files.deleteIfExists(own.path)
            file?.let { checkNotNull(key(name)) to it }
        }
    }

    private fun <T : Any> read(
        file: ReplyFile,
        content: (ReplyFile) -> T?,
    ): T? =
        try {
            content(file)
        } catch (e: IOException) {
            unreadable(file, e)
            null
        }

    private fun filesIn(folder: Path): Map<String, ReplyFile> {
        if (!isFolder(folder)) return emptyMap()
        val files =
            try {
                Files.newDirectoryStream(folder).use { it.toList() }
            } catch (_: NoSuchFileException) {
                emptyList()
            } catch (_: NotDirectoryException) {
                emptyList()
            }
        return files
            .filter { key(it.fileName.toString()) != null }
            .mapNotNull(::arrivedFile)
            .associateBy { it.path.fileName.toString() }
    }

    private fun isFolder(path: Path) = Files.isDirectory(path, NOFOLLOW_LINKS)
}

internal const val PICTURE = ".png"
internal const val WORDS = ".md"

private fun ReplyFile.endsWith(ending: String) = path.toString().endsWith(ending)

/** The file at [path] as it is now, or null if there is none or it isn't a plain file. */
internal fun arrivedFile(path: Path): ReplyFile? =
    try {
        Files
            .readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
            .takeIf { it.isRegularFile }
            ?.let { ReplyFile(path, it.size(), it.lastModifiedTime().toMillis()) }
    } catch (_: NoSuchFileException) {
        null // The sync replaced or removed it since the listing.
    }

/**
 * Whether the sync has finished this file, which is [expectedBytes] long as the receiver sent it. A
 * picture, drawing or topic tells by its contents, whatever its length. A text has nothing to tell by
 * but its length.
 */
internal fun ReplyFile.isWhole(expectedBytes: Long): Boolean =
    when {
        endsWith(PICTURE) -> endsAsPng()
        endsWith(DRAWING) -> endsAsDrawing()
        endsWith(TOPIC) -> hasTopic()
        else -> bytes >= expectedBytes
    }

private fun ReplyFile.hasTopic(): Boolean =
    try {
        topicFile() != null
    } catch (_: IOException) {
        false // As for a picture or drawing.
    }

private fun ReplyFile.endsAsDrawing(): Boolean =
    try {
        isDrawing()
    } catch (_: IOException) {
        false // As for a picture.
    }

// Every PNG ends with an empty IEND chunk: its length, its name and its checksum.
private fun ReplyFile.endsAsPng(): Boolean =
    try {
        RandomAccessFile(path.toFile(), "r").use { file ->
            file.seek(maxOf(0, bytes - PNG_END_BYTES))
            file.readInt() == 0 && file.readInt() == PNG_END_NAME && file.readInt() == PNG_END_CHECKSUM
        }
    } catch (_: IOException) {
        false // Looked at again next time. Until then the copy already here serves.
    }

private const val PNG_END_BYTES = 12
private const val PNG_END_NAME = 0x49454E44 // IEND
private const val PNG_END_CHECKSUM = -0x51BD9F7E // The bytes AE 42 60 82.
