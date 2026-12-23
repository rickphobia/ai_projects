package com.rickphobia.ricknotes.viewer

import android.content.Context
import android.widget.Toast
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.adapters.receiver.HttpSendPost
import com.rickphobia.ricknotes.core.scratch.Asked
import com.rickphobia.ricknotes.core.scratch.Delivery
import com.rickphobia.ricknotes.core.scratch.InstantSend
import com.rickphobia.ricknotes.core.scratch.Question
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.ScratchSend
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
    val picture: (Question) -> ByteArray?,
)

/**
 * Sends the Questions of [document], its path inside the Study folder. The marker comes first,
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
            instant.threads.execute {
                val delivery = instant.sends.deliver(instant.receiver, document, sent, instant.picture)
                show(choiceNote(delivery.note, id, choice, text), true)
            }
        }
    }

    companion object {
        /**
         * The app's own: notes as toasts, and HTTP to [receiver] unless that is null, which means off.
         * [asked] finds the asked question with an ID, to be drawn on the page that answers it.
         */
        fun of(
            context: Context,
            document: String,
            receiver: ReceiverAddress?,
            tapped: () -> Unit,
            asked: (Long) -> Asked?,
        ): QuestionSender {
            val unreadable = context.getString(R.string.asked_unreadable)
            val picture = { question: Question ->
                val head = question.asked?.let { runBlocking { AskedHead.load(asked(it.askedId), unreadable) } }
                questionPicture(question, head)
            }
            val route =
                receiver?.let {
                    InstantRoute(it, InstantSend(HttpSendPost(sendThreads), AppLog::i), sendThreads, picture)
                }

            @Suppress("SpreadOperator") // getString only takes varargs, and a send is one tap.
            val text = { id: Int, args: Array<Any> -> context.getString(id, *args) }
            return QuestionSender(document, route, text, tapped, SendToasts(context)::show)
        }
    }
}

private val Delivery.note: Int
    get() =
        when (this) {
            Delivery.DELIVERED -> R.string.scratch_sent
            Delivery.TOO_BIG -> R.string.scratch_sent_by_sync_too_big
            Delivery.NOT_DELIVERED -> R.string.scratch_sent_by_sync
        }

/** "Sending" gives way to the next note at once. How a Send went is never cut short: the next one waits. */
private class SendToasts(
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
