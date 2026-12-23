package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.session.writeSafely
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path

/**
 * One thing in the AI panel: a Lesson, a [reply], or an [Ask] of the student's own. [key] is its
 * files' name without the ending, which no two items share.
 */
data class AiItem(
    val key: String,
    val content: Arrived,
    val reply: Reply? = null,
)

/** What the AI panel lists, oldest first, and the keys of those the student hasn't read. */
data class AiItemsSeen(
    val items: List<AiItem>,
    val unread: Set<String>,
    /** The time of the newest one, 0 if there is none. */
    val latestMs: Long = 0,
) {
    /** Where the list opens: at the first unread item, or else the newest. */
    val opensAt: Int
        get() = items.indexOfFirst { it.key in unread }.takeIf { it >= 0 } ?: items.lastIndex.coerceAtLeast(0)
}

/**
 * Puts a Document's Lessons, Replies and Asks in one order by time, and remembers which were read in
 * [record], a file of the app's own. A Lesson's name is its time. A Reply's name has none, so it
 * keeps the time its files had when first seen: the sync can give the same file a later one.
 * Trouble with the record goes to [failed], and the list still shows.
 */
class AiItems(
    private val record: Path,
    private val failed: (IOException) -> Unit = {},
) {
    /** Lists it all, once the items in [read] are noted as read. Call it off the main thread. */
    fun list(
        lessons: List<Lesson>,
        replies: List<Reply>,
        read: Set<String> = emptySet(),
        asks: List<Ask> = emptyList(),
    ): AiItemsSeen =
        // Two Panes can show one Document, and both then keep its record.
        synchronized(lock) {
            val before = load()
            // Without a record the panel was never on here, and the Replies already showed under their Questions.
            val known = before ?: Record(read = replies.mapTo(mutableSetOf()) { it.key })
            val now = Record(known.read + read, replies.associate { it.key to it.arrivedMs } + known.replyMs)
            if (now != before) save(now)
            val taught = lessons.map { it.id to AiItem("${it.id}", it) }
            // The student's own words are nothing to read, so they never count as unread.
            val own = asks.map { it.timestamp to AiItem("$ASK_KIND-${it.timestamp}", it) }
            val timed = (own + taught + timed(replies, now.replyMs)).sortedBy { it.first }
            val items = timed.map { it.second }
            val unread = items.filter { it.content !is Ask }.mapTo(mutableSetOf()) { it.key } - now.read
            AiItemsSeen(items, unread, timed.lastOrNull()?.first ?: 0)
        }

    // Never before an earlier Reply to the same Question, in whatever order the sync brought them.
    private fun timed(
        replies: List<Reply>,
        times: Map<String, Long>,
    ): List<Pair<Long, AiItem>> =
        replies.groupBy { it.questionId }.values.flatMap { answers ->
            var last = 0L
            answers.sortedBy { it.number }.map { reply ->
                last = maxOf(last, times.getValue(reply.key))
                last to AiItem(reply.key, reply, reply)
            }
        }

    // One that can't be read costs only the reading place, so the panel starts anew.
    private fun load(): Record? =
        try {
            recordJson.decodeFromString<Record>(Files.readAllBytes(record).decodeToString())
        } catch (_: NoSuchFileException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (e: IOException) {
            failed(e)
            null
        }

    private fun save(now: Record) =
        try {
            Files.createDirectories(record.parent)
            writeSafely(record, recordJson.encodeToString(now).encodeToByteArray())
        } catch (e: IOException) {
            failed(e)
        }

    @Serializable
    private data class Record(
        val read: Set<String> = emptySet(),
        val replyMs: Map<String, Long> = emptyMap(),
    )

    private companion object {
        val lock = Any()
        val recordJson = Json { ignoreUnknownKeys = true }
    }
}

private val Reply.key get() = "$questionId-$number"
