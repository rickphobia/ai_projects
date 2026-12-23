package com.rickphobia.ricknotes.core.scratch

import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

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
 * Replies straight from the receiver wait in the app's own folder [received] until the sync brings them.
 */
class Replies(
    pdf: Path,
    received: Path? = null,
    unreadable: (ReplyFile, IOException) -> Unit = { _, _ -> },
) {
    private val pad = ScratchStore(pdf).folder
    private val items = ArrivedItems(pad.resolve(FOLDER), received, ::replyKey, unreadable)

    /** Lists the folder, and reads what is new in it but the pictures themselves. Call it off the main thread. */
    @Throws(IOException::class)
    fun look(): RepliesSeen {
        val replies =
            items
                .look()
                .map { (key, item) -> Reply(key.first, key.second, item.picture, item.size, item.words) }
                .sortedWith(compareBy({ it.questionId }, { it.number }))
        val saved =
            replies.mapTo(mutableSetOf()) { it.questionId }.filterTo(mutableSetOf()) {
                Files.isRegularFile(pad.resolve("$it.json"), NOFOLLOW_LINKS)
            }
        return RepliesSeen(replies, saved)
    }

    internal companion object {
        const val FOLDER = "replies"
    }
}

// Nine digits always fit an Int. No leading zeros, so no two names mean the same Reply.
private val REPLY_NAME = Regex("""([1-9]\d{0,8})-(0|[1-9]\d{0,8})\.(?:png|md)""")

/** The Question and number a file's [name] gives, or null if it is no part of a Reply. */
internal fun replyKey(name: String): Pair<Int, Int>? =
    REPLY_NAME.matchEntire(name)?.destructured?.let { (question, number) -> question.toInt() to number.toInt() }
