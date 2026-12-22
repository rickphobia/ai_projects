package com.rickphobia.ricknotes.core.scratch

import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes

/** One file of a Reply as it was when seen. A sync still writing it changes the size or the time. */
data class ReplyFile(
    val path: Path,
    val bytes: Long,
    val modifiedMs: Long,
)

/**
 * The study chat's [number]th answer to a Question: a [picture], its [words], or both. [size] is null
 * while the picture has no readable header, and [words] while there is no text.
 */
data class Reply(
    val questionId: Int,
    val number: Int,
    val picture: ReplyFile?,
    val size: PngSize?,
    val words: String?,
)

/** The [replies], oldest first in each Question, and which of their Questions [savedQuestions] has on disk. */
data class RepliesSeen(
    val replies: List<Reply> = emptyList(),
    val savedQuestions: Set<Int> = emptySet(),
) {
    /**
     * The Replies to Question [id]. One not [written] on and never saved has none: it only took the
     * number of a Question that is gone.
     */
    fun of(
        id: Int,
        written: Boolean,
    ): List<Reply> = if (written || id in savedQuestions) replies.filter { it.questionId == id } else emptyList()

    /** The Replies whose Question isn't in the pad of [ids] any more; [written] as in [of]. */
    fun loose(
        ids: List<Int>,
        written: (Int) -> Boolean,
    ): List<Reply> = replies.filter { it.questionId !in ids || of(it.questionId, written(it.questionId)).isEmpty() }
}

/**
 * The `replies` folder in a Document's scratch pad. Only the study chat writes there, so this only
 * ever reads. Files named any other way, such as a sync app's temporary or conflicting copies, and
 * links are passed over. A file that can't be read goes to [unreadable], once until it changes.
 */
class Replies(
    pdf: Path,
    private val unreadable: (ReplyFile, IOException) -> Unit = { _, _ -> },
) {
    private val pad = ScratchStore(pdf).folder
    private val folder = pad.resolve(FOLDER)

    // What the last look read, so a file is only opened again once it changed.
    private var sizes = emptyMap<ReplyFile, PngSize?>()
    private var texts = emptyMap<ReplyFile, String?>()

    /** Lists the folder, and reads what is new in it but the pictures themselves. Call it off the main thread. */
    @Synchronized
    @Throws(IOException::class)
    fun look(): RepliesSeen {
        val found = files().mapNotNull(::named)
        val (pictures, words) = found.map { it.second }.partition { it.path.toString().endsWith(PICTURE) }
        sizes = pictures.associateWith { if (it in sizes) sizes[it] else read(it, ReplyFile::pngSize) }
        texts = words.associateWith { if (it in texts) texts[it] else read(it, ReplyFile::words) }
        val replies =
            found
                .groupBy({ it.first }, { it.second })
                .map { (key, files) ->
                    val picture = files.firstOrNull { it in sizes }
                    Reply(key.first, key.second, picture, sizes[picture], files.firstNotNullOfOrNull(texts::get))
                }.sortedWith(compareBy({ it.questionId }, { it.number }))
        val saved =
            replies.mapTo(mutableSetOf()) { it.questionId }.filterTo(mutableSetOf()) {
                Files.isRegularFile(pad.resolve("$it.json"), NOFOLLOW_LINKS)
            }
        return RepliesSeen(replies, saved)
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

    private fun files(): List<Path> =
        try {
            if (isFolder(pad) && isFolder(folder)) Files.newDirectoryStream(folder).use { it.toList() } else emptyList()
        } catch (_: NoSuchFileException) {
            emptyList()
        }

    private fun isFolder(path: Path) = Files.isDirectory(path, NOFOLLOW_LINKS)

    /** The Question and number [file]'s name gives, with the file, or null if it is no part of a Reply. */
    private fun named(file: Path): Pair<Pair<Int, Int>, ReplyFile>? =
        NAME.matchEntire(file.fileName.toString())?.destructured?.let { (question, number) ->
            seen(file)?.let { (question.toInt() to number.toInt()) to it }
        }

    private fun seen(file: Path): ReplyFile? =
        try {
            Files
                .readAttributes(file, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
                .takeIf { it.isRegularFile }
                ?.let { ReplyFile(file, it.size(), it.lastModifiedTime().toMillis()) }
        } catch (_: NoSuchFileException) {
            null // The sync replaced or removed it since the listing.
        }

    private companion object {
        const val FOLDER = "replies"
        const val PICTURE = ".png"

        // Nine digits always fit an Int. No leading zeros, so no two names mean the same Reply.
        val NAME = Regex("""([1-9]\d{0,8})-(0|[1-9]\d{0,8})\.(?:png|md)""")
    }
}
