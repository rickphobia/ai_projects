package com.rickphobia.ricknotes.viewer

import android.content.Context
import android.widget.Toast
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.adapters.receiver.HttpSendPost
import com.rickphobia.ricknotes.core.scratch.AnswerNotSent
import com.rickphobia.ricknotes.core.scratch.Asked
import com.rickphobia.ricknotes.core.scratch.Awaited
import com.rickphobia.ricknotes.core.scratch.GoOn
import com.rickphobia.ricknotes.core.scratch.InstantSend
import com.rickphobia.ricknotes.core.scratch.NEXT
import com.rickphobia.ricknotes.core.scratch.Question
import com.rickphobia.ricknotes.core.scratch.STOP
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.scratch.SendWay
import com.rickphobia.ricknotes.core.scratch.SentQuestion
import com.rickphobia.ricknotes.core.scratch.SentSignal
import com.rickphobia.ricknotes.core.scratch.hasUnsentWriting
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.runBlocking
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/** Talks to the receiver and draws Sends, apart from the save thread so a slow receiver never holds up a save. */
internal val sendThreads = Executors.newCachedThreadPool { Thread(it, "instant-send") }

/** Where a Send goes besides its marker: straight to the [receiver], as the Question [picture] draws. */
internal class InstantRoute(
    val receiver: ReceiverAddress,
    val sends: InstantSend,
    val threads: Executor,
    val order: PostOrder = PostOrder(),
    val picture: (Question) -> ByteArray?,
)

// Both Panes, and a panel made anew when the screen turns, post in one order.
internal val postOrder = PostOrder()

/**
 * Sends the Questions of the PDF at [document] inside the Study folder, its Nexts and its Stops. The
 * marker comes first, always. Only then does the Send also take the [instant] route, when the owner set
 * a receiver.
 * [waiting] tells the student how it went. [tapped] runs at each send, before anything else.
 */
internal class QuestionSender(
    private val document: String,
    private val instant: InstantRoute?,
    private val waiting: WaitingState,
    private val tapped: () -> Unit = {},
) {
    fun send(
        pad: ScratchPad,
        id: Int,
        choice: ScratchSend,
    ) {
        tapped()
        pad.send(id, choice) { result ->
            val sent = result.getOrNull()
            if (sent == null) {
                AppLog.e("couldn’t send scratch Q$id", result.exceptionOrNull())
                waiting.notSent(choice.kind, id)
            } else {
                AppLog.i("sent scratch Q$id (${choice.kind})")
                if (instant == null) waiting.tapped(Awaited.of(sent, SendWay.SAVED)) else post(sent, instant)
            }
        }
    }

    private fun post(
        sent: SentQuestion,
        route: InstantRoute,
    ) {
        val tap = Awaited.of(sent, SendWay.SENDING)
        waiting.tapped(tap)
        route.order.send(route.threads) {
            waiting.went(tap.key, route.sends.deliver(route.receiver, document, sent, route.picture))
        }
    }

    /**
     * Goes on from Question [id], or from no Question. [ended] hears, from any thread, that it has
     * gone, or that it couldn't be sent at all.
     */
    fun next(
        pad: ScratchPad,
        id: Int?,
        how: GoOn,
        ended: (sent: Boolean) -> Unit,
    ) = signal(NEXT, pad, id, how, ended)

    /** Tells the study chat to wrap up, and first sends what isn't sent yet on Question [id], if there is one. */
    fun stop(
        pad: ScratchPad,
        id: Int?,
    ) {
        val isUnsent = id != null && pad.hasUnsentWriting(id)
        if (isUnsent) send(pad, checkNotNull(id), ScratchSend.UNFINISHED)
        signal(STOP, pad, id, if (isUnsent) GoOn.SENT_FIRST else GoOn.DIRECTLY) {}
    }

    private fun signal(
        kind: String,
        pad: ScratchPad,
        id: Int?,
        how: GoOn,
        ended: (sent: Boolean) -> Unit,
    ) {
        tapped()
        pad.signal(kind, id, how) { result ->
            val signal = result.getOrNull()
            when {
                signal == null -> {
                    notSent(kind, result.exceptionOrNull(), ended)
                }

                instant == null -> {
                    ended(true)
                    waiting.tapped(Awaited.of(signal, SendWay.SAVED))
                }

                else -> {
                    post(signal, instant, ended)
                }
            }
        }
    }

    private fun notSent(
        kind: String,
        error: Throwable?,
        ended: (Boolean) -> Unit,
    ) {
        ended(false)
        AppLog.e("couldn’t send a $kind", error)
        // The line about the Send that failed has said it already.
        if (error !is AnswerNotSent) waiting.notSent(kind)
    }

    private fun post(
        signal: SentSignal,
        route: InstantRoute,
        ended: (Boolean) -> Unit,
    ) {
        val tap = Awaited.of(signal, SendWay.SENDING)
        waiting.tapped(tap)
        route.order.afterSends(route.threads) {
            val delivery = route.sends.deliver(route.receiver, document, signal)
            ended(true)
            waiting.went(tap.key, delivery)
        }
    }

    companion object {
        /**
         * The app's own: over HTTP to [receiver] unless that is null, which means off. [picture] is as in
         * [InstantRoute].
         */
        fun of(
            document: String,
            receiver: ReceiverAddress?,
            waiting: WaitingState,
            tapped: () -> Unit,
            picture: (Question) -> ByteArray?,
        ) = QuestionSender(document, receiver?.let { instantRoute(it, picture) }, waiting, tapped)
    }
}

/** Draws a Question for a Send. [asked] finds the asked question with an ID, for the page that answers it. */
internal fun questionPictures(
    context: Context,
    asked: (Long) -> Asked?,
): (Question) -> ByteArray? {
    val unreadable = context.getString(R.string.asked_unreadable)
    return { question ->
        val head = question.asked?.let { runBlocking { AskedHead.load(asked(it.askedId), unreadable) } }
        questionPicture(question, head)
    }
}

/** Over HTTP to [receiver]. */
internal fun instantRoute(
    receiver: ReceiverAddress,
    picture: (Question) -> ByteArray?,
) = InstantRoute(receiver, InstantSend(HttpSendPost(sendThreads), AppLog::i), sendThreads, postOrder, picture)

/** The notes about a Start. "Starting" gives way to the next note at once. How it went is never cut short. */
internal class SendToasts(
    private val context: Context,
) {
    // Touched only on the main thread.
    private var sending: Toast? = null

    fun show(
        note: String,
        isFinal: Boolean,
    ) = context.mainExecutor.execute {
        sending?.cancel()
        val toast = Toast.makeText(context, note, Toast.LENGTH_LONG)
        toast.show()
        sending = toast.takeUnless { isFinal }
    }
}
