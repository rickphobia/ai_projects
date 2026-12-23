package com.rickphobia.ricknotes.viewer

import android.content.Context
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.Asks
import com.rickphobia.ricknotes.core.scratch.Delivery
import com.rickphobia.ricknotes.core.scratch.Question
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.boundsOf
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.logging.AppLog
import java.util.concurrent.Executor

/**
 * Keeps the picture of each Ask for the AI panel, on [threads]. [question] draws a Question, and
 * [cut] leaves only the part of a whole page that was asked about.
 */
internal class AskShelf(
    val asks: Asks,
    val threads: Executor,
    val question: (Question) -> ByteArray?,
    val cut: (ByteArray, PagePart) -> ByteArray,
)

/**
 * Sends the student's own questions about the PDF at [document]: like a Send, the marker first and then
 * the [route] if there is a receiver. [text], [tapped] and [show] are as in [QuestionSender].
 */
internal class AskSender(
    private val document: String,
    private val route: InstantRoute?,
    private val shelf: AskShelf,
    private val text: (Int, Array<Any>) -> String,
    private val tapped: () -> Unit = {},
    private val show: (note: String, isFinal: Boolean) -> Unit,
) {
    /** One Ask whose marker is on disk. [name] says where it was asked. */
    private class Asked(
        val name: String,
        val timestamp: Long,
        val part: PagePart,
        val draw: () -> ByteArray?,
        val deliver: (InstantRoute, () -> ByteArray?) -> Delivery,
    )

    /** Asks about Question [id]. */
    fun question(
        pad: ScratchPad,
        id: Int,
    ) {
        tapped()
        val name = text(R.string.scratch_question, arrayOf(id))
        pad.send(id, ScratchSend.ASK) { result ->
            finish(name, result) { sent ->
                val question = sent.question
                val part = PagePart.of(boundsOf(question.strokes), question.heightPt)
                Asked(name, sent.timestamp, part, { shelf.question(question) }) { to, picture ->
                    to.sends.deliver(to.receiver, document, sent) { picture() }
                }
            }
        }
    }

    /** Asks about a page of the Document. */
    fun page(
        pad: ScratchPad,
        page: PageToAsk,
    ) {
        tapped()
        val name = text(R.string.ask_page, arrayOf(page.ask.pageNumber))
        pad.askPage(page.ask, page.saveInk) { result ->
            finish(name, result) { sent ->
                val part = PagePart.of(sent.ask.boxPt, sent.ask.heightPt)
                Asked(name, sent.timestamp, part, page.draw) { to, picture ->
                    to.sends.deliver(to.receiver, document, sent, picture)
                }
            }
        }
    }

    private fun <T> finish(
        name: String,
        result: Result<T>,
        asked: (T) -> Asked,
    ) {
        val ask =
            result.map(asked).getOrElse {
                AppLog.e("couldn’t send an Ask", it)
                return note(R.string.ask_failed, name)
            }
        AppLog.i("asked about $name")
        if (route == null) {
            note(R.string.ask_saved, name)
            shelf.threads.execute { drawn(ask) }
        } else {
            note(R.string.ask_sending, name, isFinal = false)
            route.order.send(route.threads) {
                // On the shelf first: a receiver that hangs must not keep it out of the AI panel.
                val picture = drawn(ask)
                note(ask.deliver(route) { picture.getOrThrow() }.note, name)
            }
        }
    }

    // Drawn once for both. The marker stands without it, so any failure only costs the picture.
    private fun drawn(ask: Asked): Result<ByteArray?> {
        val picture = runCatching(ask.draw)
        picture
            .mapCatching { png -> png?.let { shelf.asks.keep(ask.timestamp, shelf.cut(it, ask.part)) } }
            .onFailure { AppLog.w("no picture of an Ask", it) }
        return picture
    }

    private fun note(
        note: Int,
        name: String,
        isFinal: Boolean = true,
    ) = show(text(note, arrayOf(name)), isFinal)

    companion object {
        /** The app's own: notes as toasts, and HTTP to [receiver] as in [QuestionSender.of]. */
        fun of(
            context: Context,
            document: String,
            receiver: ReceiverAddress?,
            shelf: AskShelf,
            tapped: () -> Unit,
        ): AskSender {
            val route = receiver?.let { instantRoute(it, shelf.question) }
            return AskSender(document, route, shelf, context::text, tapped, SendToasts(context)::show)
        }
    }
}

private val Delivery.note: Int
    get() =
        when (this) {
            Delivery.DELIVERED -> R.string.ask_sent
            Delivery.TOO_BIG -> R.string.ask_by_sync_too_big
            Delivery.NOT_DELIVERED -> R.string.ask_by_sync
        }

/** From [top] to [bottom] of a page, each as a share of its height. */
internal data class PagePart(
    val top: Float,
    val bottom: Float,
) {
    companion object {
        /** What is round [box] on a page [heightPt] high, or all of it without a box. */
        fun of(
            box: PageRect?,
            heightPt: Float,
        ): PagePart {
            if (box == null) return PagePart(0f, 1f)
            val around = box.grownBy(RED_MARK_MARGIN_PT)
            return PagePart((around.top / heightPt).coerceIn(0f, 1f), (around.bottom / heightPt).coerceIn(0f, 1f))
        }
    }
}
