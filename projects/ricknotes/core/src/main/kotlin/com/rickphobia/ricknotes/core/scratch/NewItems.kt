package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import java.io.IOException
import java.util.Base64

/**
 * One thing the study chat wrote, straight from the receiver. [id] is its files' name without the
 * ending. Only a Lesson has a [drawing], a whole HTML page, or a topic in [about].
 */
internal class NewItem(
    val kind: Kind,
    val id: String,
    val text: String?,
    val png: ByteArray?,
    val drawing: String? = null,
    val about: TopicFile? = null,
) {
    enum class Kind { ASKED, REPLY, LESSON }
}

/**
 * The receiver's answer: the [items] since the last one, what to ask with [next] time, and how the
 * student's own [sends] stand, or null from a receiver that doesn't tell. [can] has the kinds of tap it
 * takes beyond those every receiver does.
 */
internal class NewItems(
    val next: Long,
    val items: List<NewItem>,
    val sends: Map<TapKey, TapState>? = null,
    val can: Set<String> = emptySet(),
) {
    /** The newest Reply to each Question. */
    val replies: Map<Int, Int>
        get() =
            items
                .filter { it.kind == NewItem.Kind.REPLY }
                .mapNotNull { replyKey(it.id + WORDS) }
                .groupBy({ it.first }, { it.second })
                .mapValues { it.value.max() }
}

/** What came back for one request. */
class ReceiverAnswer(
    val status: Int,
    val body: ByteArray,
)

/** Asks the receiver for what is new. The app's adapter uses HTTP and tests answer themselves. */
fun interface NewItemsGet {
    /** @throws IOException when there is no answer in time, or it is over [NewItemsPoll.MAX_ANSWER_BYTES]. */
    fun get(
        address: ReceiverAddress,
        document: String,
        since: Long?,
    ): ReceiverAnswer
}

/**
 * Fetches what the study chat wrote for one Document into [received], ahead of the folder sync. [log]
 * never gets the address, the [document]'s folder, an item's contents or an exception's message.
 */
class NewItemsPoll(
    private val document: String,
    private val received: ReceivedItems,
    private val get: NewItemsGet,
    private val log: (String) -> Unit,
    private val can: (Set<String>) -> Unit = {},
) {
    // [can] gets the kinds of tap the receiver takes beyond the old ones: none from an older one.
    private var lastProblem: String? = null

    /** Asks once, and tells whether that worked; [hears] gets how. Slow: call it off the main thread. */
    fun ask(
        address: ReceiverAddress,
        hears: HearsReceiver = HearsReceiver.Nobody,
    ): Boolean = answered(address, hears).also { if (!it) hears.silent() }

    @Suppress("TooGenericExceptionCaught") // Whatever the receiver answers, the synced files still come.
    private fun answered(
        address: ReceiverAddress,
        hears: HearsReceiver,
    ): Boolean =
        try {
            val answer = get.get(address, document, received.cursor())
            if (answer.status == OK) {
                val new = decodeNewItems(answer.body) { log("receiver: passed over an item it can't read") }
                can(new.can)
                hears.coming(new.replies, new.sends)
                received.store(new)
                hears.answered(new.sends)
                if (new.items.isNotEmpty()) log("receiver: ${new.items.size} new items")
                lastProblem = null
            } else {
                failed("HTTP ${answer.status}")
            }
            answer.status == OK
        } catch (e: Exception) {
            failed(e.javaClass.simpleName)
            false
        }

    // Asked every few seconds: the same problem is logged once, not each time.
    private fun failed(problem: String) {
        if (problem != lastProblem) log("receiver: $problem, new items wait for the sync")
        lastProblem = problem
    }

    companion object {
        const val MAX_ANSWER_BYTES = 32_000_000
        private const val OK = 200
    }
}

/** How long to wait before asking again: a few seconds, or longer and longer while nothing answers. */
class PollPace {
    private var waitMs = EVERY_MS

    fun next(answered: Boolean): Long {
        waitMs = if (answered) EVERY_MS else minOf(waitMs * 2, MAX_WAIT_MS)
        return waitMs
    }

    companion object {
        const val EVERY_MS = 3_000L
        const val MAX_WAIT_MS = 60_000L
    }
}

/** The receiver's contract, version 1: `docs/how-it-works.md`, "Questions from the study chat". */
@Serializable
private data class AnswerMessage(
    val v: Int,
    val next: Long,
    val items: List<JsonElement>,
    val sends: JsonElement? = null,
    val can: JsonElement? = null,
)

@Serializable
private data class ItemMessage(
    val kind: String = "",
    val id: String = "",
    val text: String? = null,
    val png: String? = null,
    val html: JsonElement? = null,
    val topic: JsonElement? = null,
    val topicNumbers: JsonElement? = null,
)

private val answerJson = Json { ignoreUnknownKeys = true }

/** One bad item goes to [passedOver] and never holds up the rest. @throws IllegalArgumentException for a bad answer. */
internal fun decodeNewItems(
    body: ByteArray,
    passedOver: () -> Unit,
): NewItems {
    val answer = answerJson.decodeFromString<AnswerMessage>(body.decodeToString())
    require(answer.v == 1 && answer.next >= 0) { "not an answer of version 1" }
    val items =
        answer.items.mapNotNull { item ->
            try {
                answerJson.decodeFromJsonElement<ItemMessage>(item).checked()
            } catch (_: IllegalArgumentException) {
                null
            }.also { if (it == null) passedOver() }
        }
    return NewItems(answer.next, items, decodeSendStates(answer.sends), decodeKinds(answer.can))
}

// The ID becomes a file's name, so only the names the sync would bring are taken.
private fun ItemMessage.checked(): NewItem? {
    val type =
        when (kind) {
            "asked" -> NewItem.Kind.ASKED.takeIf { askedKey(id + WORDS) != null }
            "lesson" -> NewItem.Kind.LESSON.takeIf { askedKey(id + WORDS) != null }
            "reply" -> NewItem.Kind.REPLY.takeIf { replyKey(id + WORDS) != null }
            else -> null
        }
    val words = text?.takeIf { it.isNotBlank() }
    val picture = png?.takeIf { it.isNotEmpty() }?.let { Base64.getDecoder().decode(it) }
    // Without its drawing, topic or numbers, or with a broken one, the item still arrives and shows.
    val drawing = (html as? JsonPrimitive)?.contentOrNull?.takeIf { type == NewItem.Kind.LESSON && it.isDrawing() }
    val lessonTopic = if (type == NewItem.Kind.LESSON) decodeLessonTopic(topic) else null
    val numbers =
        if (type == NewItem.Kind.ASKED || type == NewItem.Kind.LESSON) {
            decodeTopicNumbers(topicNumbers)
        } else {
            emptyList()
        }
    val about = TopicFile(lessonTopic, numbers).takeUnless { it.isEmpty }
    return type
        ?.takeIf { words != null || picture != null }
        ?.let { NewItem(it, id, words, picture, drawing, about) }
}
