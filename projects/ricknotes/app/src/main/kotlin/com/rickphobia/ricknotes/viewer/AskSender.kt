package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.scratch.Asks
import com.rickphobia.ricknotes.core.scratch.Awaited
import com.rickphobia.ricknotes.core.scratch.Delivery
import com.rickphobia.ricknotes.core.scratch.ItemAsk
import com.rickphobia.ricknotes.core.scratch.Question
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.scratch.SendWay
import com.rickphobia.ricknotes.core.scratch.askQuestion
import com.rickphobia.ricknotes.core.session.PageRect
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
 * the [route] if there is a receiver. [waiting] and [tapped] are as in [QuestionSender].
 */
internal class AskSender(
    private val document: String,
    private val route: InstantRoute?,
    private val shelf: AskShelf,
    private val waiting: WaitingState,
    private val tapped: () -> Unit = {},
) {
    /** One Ask whose marker is on disk. [tap] says how to wait for its answer. */
    private class Asked(
        val tap: (SendWay) -> Awaited,
        val part: PagePart,
        val draw: () -> ByteArray?,
        val deliver: (InstantRoute, () -> ByteArray?) -> Delivery,
    )

    /** Asks about a circled part [boxPt] of the [frozen] Question snapshot captured at [liftedMs]. */
    fun question(
        pad: ScratchPad,
        frozen: Question,
        boxPt: PageRect,
        liftedMs: Long,
    ) {
        tapped()
        pad.askQuestion(frozen, boxPt, liftedMs) { result ->
            finish(result, { waiting.notSent(ScratchSend.ASK.kind, questionId = frozen.id) }) { sent ->
                val question = sent.question
                val part = PagePart.of(sent.boxPt, Paper.WIDTH_PT.toFloat(), question.heightPt)
                Asked({ Awaited.of(sent, it) }, part, { shelf.question(question) }) { to, picture ->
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
        pad.askPage(
            page.ask,
            page.saveInk,
            { result ->
                finish(result, { waiting.notSent(ScratchSend.ASK.kind, pageNumber = page.ask.pageNumber) }) { sent ->
                    val part = PagePart.of(sent.ask.boxPt, sent.ask.widthPt, sent.ask.heightPt)
                    Asked({ Awaited.of(sent, it) }, part, page.draw) { to, picture ->
                        to.sends.deliver(to.receiver, document, sent, picture)
                    }
                }
            },
            liftedMs = page.timestampMs,
        )
    }

    /** Asks about an item in the AI panel with its frozen picture bytes. */
    fun item(
        pad: ScratchPad,
        ask: ItemAsk,
        liftedMs: Long,
        picture: () -> ByteArray?,
    ) {
        tapped()
        pad.askItem(ask, liftedMs) { result ->
            finish(result, { waiting.notSent(ScratchSend.ASK.kind, about = ask.about) }) { sent ->
                val part = PagePart.of(sent.ask.boxPt, sent.ask.widthPt, sent.ask.heightPt)
                Asked({ Awaited.of(sent, it) }, part, picture) { to, bytes ->
                    to.sends.deliver(to.receiver, document, sent, bytes)
                }
            }
        }
    }

    private fun <T> finish(
        result: Result<T>,
        failed: () -> Unit,
        asked: (T) -> Asked,
    ) {
        val ask =
            result.map(asked).getOrElse {
                AppLog.e("couldn’t send an Ask", it)
                return failed()
            }
        val tap = ask.tap(if (route == null) SendWay.SAVED else SendWay.SENDING)
        val what = tap.questionId?.let { "Q$it" } ?: tap.about?.kind ?: "page ${tap.pageNumber}"
        AppLog.i("asked about $what")
        waiting.tapped(tap)
        if (route == null) {
            shelf.threads.execute { drawn(ask, tap.timestamp) }
        } else {
            route.order.send(route.threads) {
                // On the shelf first: a receiver that hangs must not keep it out of the AI panel.
                val picture = drawn(ask, tap.timestamp)
                waiting.went(tap.key, ask.deliver(route) { picture.getOrThrow() })
            }
        }
    }

    // Drawn once for both. The marker stands without it, so any failure only costs the picture.
    private fun drawn(
        ask: Asked,
        timestamp: Long,
    ): Result<ByteArray?> {
        val picture = runCatching(ask.draw)
        picture
            .mapCatching { png -> png?.let { shelf.asks.keep(timestamp, shelf.cut(it, ask.part)) } }
            .onFailure { AppLog.w("no picture of an Ask", it) }
        return picture
    }

    companion object {
        /** The app's own: over HTTP to [receiver] as in [QuestionSender.of]. */
        fun of(
            document: String,
            receiver: ReceiverAddress?,
            shelf: AskShelf,
            waiting: WaitingState,
            tapped: () -> Unit,
        ): AskSender {
            val route = receiver?.let { instantRoute(it, shelf.question) }
            return AskSender(document, route, shelf, waiting, tapped)
        }
    }
}

/**
 * The part of a page to show in "You asked", each side as a share of the page's width or height.
 * Cutting all four sides keeps a small circle at its place on a white strip as wide as the page.
 */
internal data class PagePart(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    companion object {
        val WHOLE = PagePart(0f, 0f, 1f, 1f)

        /** What is round [box] on a page [widthPt] by [heightPt], or all of it without a box. */
        fun of(
            box: PageRect?,
            widthPt: Float,
            heightPt: Float,
        ): PagePart {
            if (box == null) return WHOLE
            val around = box.grownBy(RED_MARK_MARGIN_PT)
            return PagePart(
                left = (around.left / widthPt).coerceIn(0f, 1f),
                top = (around.top / heightPt).coerceIn(0f, 1f),
                right = (around.right / widthPt).coerceIn(0f, 1f),
                bottom = (around.bottom / heightPt).coerceIn(0f, 1f),
            )
        }
    }
}
