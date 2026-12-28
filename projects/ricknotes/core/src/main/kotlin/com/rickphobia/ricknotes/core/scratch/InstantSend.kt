package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Base64

/** Posts the body of one Send, Ask or signal to the receiver. The app's adapter uses HTTP and tests record the call. */
fun interface SendPost {
    /** The answer's HTTP status. @throws java.io.IOException when there is no answer in time. */
    fun post(
        address: ReceiverAddress,
        body: ByteArray,
    ): Int
}

/** How a Send whose marker is already written fared with the receiver. */
enum class Delivery { DELIVERED, TOO_BIG, NOT_DELIVERED }

/**
 * Hands a Send to the receiver, once and with no retry: the Send marker is on disk already and the
 * folder sync brings it. [log] gets the Question's number and what happened, never the address,
 * the picture or an exception's message, which can name the address.
 */
class InstantSend(
    private val post: SendPost,
    private val log: (String) -> Unit,
) {
    /**
     * Slow: never call it on the UI or save thread. [document] is the PDF's path inside the Study
     * folder. [picture] draws the Question as a PNG, or gives null when it is too tall to draw.
     */
    fun deliver(
        address: ReceiverAddress,
        document: String,
        sent: SentQuestion,
        picture: (Question) -> ByteArray?,
    ): Delivery =
        deliver(address, "instant Send of Q${sent.question.id}") {
            picture(sent.question)?.let { body(document, sent, it) }
        }

    /** Slow as well. A Next, Stop, Rest or Back has no picture. */
    fun deliver(
        address: ReceiverAddress,
        document: String,
        signal: SentSignal,
    ): Delivery =
        deliver(address, "instant ${signal.kind}") {
            val message = signal.run { SignalMessage(1, document, kind, timestamp, questionId, after, minutes) }
            messageJson.encodeToString(message).encodeToByteArray()
        }

    /** Slow as well. [picture] draws the whole page with its ink, or gives null as for a Send. */
    fun deliver(
        address: ReceiverAddress,
        document: String,
        sent: SentAsk,
        picture: () -> ByteArray?,
    ): Delivery =
        deliver(address, "instant Ask") {
            picture()?.let { png ->
                val ask = sent.ask
                val message =
                    AskMessage(
                        v = 1,
                        document = document,
                        kind = ASK_KIND,
                        timestamp = sent.timestamp,
                        pageId = ask.pageId.value,
                        pageNumber = ask.pageNumber,
                        boxPt = ask.boxNumbers(),
                        pageSizePt = ask.sizeNumbers(),
                        circled = ask.circled.orNull(),
                        png = Base64.getEncoder().encodeToString(png),
                    )
                messageJson.encodeToString(message).encodeToByteArray()
            }
        }

    /** Slow as well. [picture] returns the frozen picture bytes of the AI panel item. */
    fun deliver(
        address: ReceiverAddress,
        document: String,
        sent: SentItemAsk,
        picture: () -> ByteArray?,
    ): Delivery =
        deliver(address, "instant Ask on ${sent.ask.about.kind}") {
            picture()?.let { png ->
                val ask = sent.ask
                val message =
                    ItemAskMessage(
                        v = 1,
                        document = document,
                        kind = ASK_KIND,
                        timestamp = sent.timestamp,
                        about = ask.about,
                        boxPt = ask.boxPt.toNumbers(),
                        pageSizePt = listOf(ask.widthPt, ask.heightPt),
                        circled = true,
                        png = Base64.getEncoder().encodeToString(png),
                    )
                messageJson.encodeToString(message).encodeToByteArray()
            }
        }

    @Suppress("TooGenericExceptionCaught") // Whatever goes wrong, the marker stands and the student is told.
    private fun deliver(
        address: ReceiverAddress,
        name: String,
        body: () -> ByteArray?,
    ): Delivery =
        try {
            val bytes = body()
            if (bytes == null || bytes.size > MAX_BODY_BYTES) {
                log("$name: too big, left to the sync")
                Delivery.TOO_BIG
            } else {
                val status = post.post(address, bytes)
                log("$name: HTTP $status for ${bytes.size} bytes")
                if (status in SUCCESS) Delivery.DELIVERED else Delivery.NOT_DELIVERED
            }
        } catch (e: Throwable) {
            log("$name: ${e.javaClass.simpleName}, left to the sync")
            Delivery.NOT_DELIVERED
        }

    private fun body(
        document: String,
        sent: SentQuestion,
        png: ByteArray,
    ): ByteArray {
        val id = sent.question.id
        val message =
            SendMessage(
                v = 1,
                document = document,
                questionId = id,
                questionNumber = id,
                kind = sent.choice.kind,
                confidence = sent.choice.confidence,
                heightPt = sent.question.heightPt,
                timestamp = sent.timestamp,
                askedId = sent.question.asked?.askedId,
                unfinished = sent.choice.isUnfinished.orNull(),
                circled = sent.circled.orNull(),
                boxPt = sent.boxPt?.toNumbers(),
                pageSizePt = sent.boxPt?.let { listOf(Paper.WIDTH_PT.toFloat(), sent.question.heightPt) },
                png = Base64.getEncoder().encodeToString(png),
            )
        return messageJson.encodeToString(message).encodeToByteArray()
    }

    companion object {
        const val MAX_BODY_BYTES = 10_000_000
        private val SUCCESS = 200..299
    }
}

/** The receiver's contract, version 1: `docs/how-it-works.md`, "Instant Send". */
@Serializable
private data class SendMessage(
    val v: Int,
    val document: String,
    val questionId: Int,
    val questionNumber: Int,
    val kind: String,
    val confidence: Int?,
    val heightPt: Float,
    val timestamp: Long,
    val askedId: Long?,
    val unfinished: Boolean?,
    val circled: Boolean? = null,
    val boxPt: List<Float>? = null,
    val pageSizePt: List<Float>? = null,
    val png: String,
)

@Serializable
private data class SignalMessage(
    val v: Int,
    val document: String,
    val kind: String,
    val timestamp: Long,
    val questionId: Int?,
    val after: Long?,
    val minutes: Int?,
)

@Serializable
private data class AskMessage(
    val v: Int,
    val document: String,
    val kind: String,
    val timestamp: Long,
    val pageId: String,
    val pageNumber: Int,
    val boxPt: List<Float>?,
    val pageSizePt: List<Float>,
    val circled: Boolean? = null,
    val png: String,
)

@Serializable
private data class ItemAskMessage(
    val v: Int,
    val document: String,
    val kind: String,
    val timestamp: Long,
    val about: ItemAbout,
    val boxPt: List<Float>,
    val pageSizePt: List<Float>,
    val circled: Boolean,
    val png: String,
)

// Skip, Stuck and Ask leave Confidence out instead of sending null, and a page nobody asked for its askedId.
private val messageJson = Json { explicitNulls = false }
