package com.rickphobia.ricknotes.viewer

import android.content.Context
import android.widget.Toast
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.adapters.receiver.HttpSendPost
import com.rickphobia.ricknotes.core.scratch.AnswerNotSent
import com.rickphobia.ricknotes.core.scratch.Asked
import com.rickphobia.ricknotes.core.scratch.Delivery
import com.rickphobia.ricknotes.core.scratch.GoOn
import com.rickphobia.ricknotes.core.scratch.InstantSend
import com.rickphobia.ricknotes.core.scratch.Question
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.scratch.SentNext
import com.rickphobia.ricknotes.core.scratch.SentQuestion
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
 * Sends the Questions of the PDF at [document] inside the Study folder, and its Nexts. The marker comes first,
 * always. Only then does the Send also take the [instant] route, when the owner set a receiver.
 * [show] tells the student how it went, from any thread; a note that is not final is soon replaced.
 * [tapped] runs at each send, before anything else.
 */
internal class QuestionSender(
    private val document: String,
    private val instant: InstantRoute?,
    private val text: (Int, Array<Any>) -> String,
    private val tapped: () -> Unit = {},
    private val show: (note: String, isFinal: Boolean) -> Unit,
) {
    fun send(
        pad: ScratchPad,
        id: Int,
        choice: ScratchSend,
    ) {
        tapped()
        pad.send(id, choice) { result -> tell(id, choice, result) }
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
    ) {
        tapped()
        pad.next(id, how) { result ->
            val next = result.getOrNull()
            when {
                next == null -> notSent(result.exceptionOrNull(), ended)
                instant == null -> told(R.string.next_saved, ended)
                else -> post(next, instant, ended)
            }
        }
    }

    private fun notSent(
        error: Throwable?,
        ended: (Boolean) -> Unit,
    ) {
        ended(false)
        AppLog.e("couldn’t send a Next", error)
        // The note of the Send that failed has said it already.
        if (error !is AnswerNotSent) show(text(R.string.next_failed, emptyArray()), true)
    }

    private fun told(
        note: Int,
        ended: (Boolean) -> Unit,
    ) {
        ended(true)
        show(text(note, emptyArray()), true)
    }

    private fun post(
        next: SentNext,
        route: InstantRoute,
        ended: (Boolean) -> Unit,
    ) = route.order.afterSends(route.threads) {
        val delivery = route.sends.deliver(route.receiver, document, next)
        told(if (delivery == Delivery.DELIVERED) R.string.next_sent else R.string.next_by_sync, ended)
    }

    private fun tell(
        id: Int,
        choice: ScratchSend,
        result: Result<SentQuestion>,
    ) {
        val error = result.exceptionOrNull()
        if (error == null) {
            AppLog.i("sent scratch Q$id (${choice.kind})")
        } else {
            AppLog.e("couldn’t send scratch Q$id", error)
        }
        val sent = result.getOrNull()
        if (sent == null || instant == null) {
            show(sendNote(id, choice, error, text), true)
        } else {
            show(choiceNote(R.string.scratch_sending, id, choice, text), false)
            instant.order.send(instant.threads) {
                val delivery = instant.sends.deliver(instant.receiver, document, sent, instant.picture)
                show(choiceNote(delivery.note, id, choice, text), true)
            }
        }
    }

    companion object {
        /**
         * The app's own: notes as toasts, and HTTP to [receiver] unless that is null, which means off.
         * [asked] is as in [questionPictures].
         */
        fun of(
            context: Context,
            document: String,
            receiver: ReceiverAddress?,
            tapped: () -> Unit,
            asked: (Long) -> Asked?,
        ): QuestionSender {
            val route = receiver?.let { instantRoute(it, questionPictures(context, asked)) }
            return QuestionSender(document, route, context::text, tapped, SendToasts(context)::show)
        }
    }
}

@Suppress("SpreadOperator") // getString only takes varargs, and a send is one tap.
internal fun Context.text(
    id: Int,
    args: Array<Any>,
): String = getString(id, *args)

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

private val Delivery.note: Int
    get() =
        when (this) {
            Delivery.DELIVERED -> R.string.scratch_sent
            Delivery.TOO_BIG -> R.string.scratch_sent_by_sync_too_big
            Delivery.NOT_DELIVERED -> R.string.scratch_sent_by_sync
        }

/** "Sending" gives way to the next note at once. How a Send went is never cut short: the next one waits. */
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
