package com.rickphobia.ricknotes.rest

import android.content.Context
import com.rickphobia.ricknotes.adapters.receiver.HttpSendPost
import com.rickphobia.ricknotes.core.scratch.Awaited
import com.rickphobia.ricknotes.core.scratch.BACK
import com.rickphobia.ricknotes.core.scratch.InstantSend
import com.rickphobia.ricknotes.core.scratch.REST
import com.rickphobia.ricknotes.core.scratch.Rest
import com.rickphobia.ricknotes.core.scratch.ScratchStore
import com.rickphobia.ricknotes.core.scratch.SendWay
import com.rickphobia.ricknotes.core.scratch.SentSignal
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.ink.SaveThread
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.viewer.PostOrder
import com.rickphobia.ricknotes.viewer.WaitingState
import com.rickphobia.ricknotes.viewer.postOrder
import com.rickphobia.ricknotes.viewer.sendThreads
import com.rickphobia.ricknotes.viewer.waitingOf
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/** Tells the study chat of a break. */
internal interface BreakTeller {
    /** Whether the receiver is known to take the [kind] of tap. */
    fun can(kind: String): Boolean

    fun began(rest: Rest)

    /** The student is back at [nowMs]. What this returns ends once that was posted, well or badly. */
    fun back(
        rest: Rest,
        nowMs: Long,
    ): CompletableFuture<*>
}

/** What a [ChatTeller] works on: [saves] is where markers are written, [posts] where the receiver is asked. */
internal class TellerThreads(
    val saves: (() -> Unit) -> Unit,
    val posts: Executor,
    val order: PostOrder,
)

/**
 * Tells it as a Next: the marker first, then the POST to the [receiver]. It needs no open pad, as a break
 * can end while its Document is closed. [waiting] has the waiting line of the PDF at a path.
 */
internal class ChatTeller(
    private val receiver: () -> ReceiverAddress?,
    private val sends: InstantSend,
    private val threads: TellerThreads,
    private val waiting: (pdf: String) -> WaitingState,
) : BreakTeller {
    override fun can(kind: String): Boolean = receiver() != null && kind in ReceiverKinds.known.orEmpty()

    override fun began(rest: Rest) {
        val signal = SentSignal(REST, null, null, rest.timestamp, rest.minutes)
        // The countdown runs either way, so a failure is only logged.
        send(rest, signal, onMarker = {}) { AppLog.e("couldn't tell of a break", it) }
    }

    override fun back(
        rest: Rest,
        nowMs: Long,
    ): CompletableFuture<*> {
        val signal = SentSignal(BACK, null, rest.timestamp, nowMs)
        val line = waiting(rest.pdf)
        return send(rest, signal, { line.tapped(Awaited.of(signal, it)) }) {
            AppLog.e("couldn't tell that the break ended", it)
            line.notSent(BACK)
        }
    }

    private fun send(
        rest: Rest,
        signal: SentSignal,
        onMarker: (SendWay) -> Unit,
        failed: (IOException) -> Unit,
    ): CompletableFuture<*> {
        val address = receiver()
        val ended = CompletableFuture<Unit>()
        threads.saves {
            try {
                ScratchStore(Path.of(rest.pdf)).send(signal)
                onMarker(if (address == null) SendWay.SAVED else SendWay.SENDING)
                if (address == null) ended.complete(Unit) else post(rest, signal, address, ended)
            } catch (e: IOException) {
                failed(e)
                ended.complete(Unit)
            }
        }
        return ended
    }

    private fun post(
        rest: Rest,
        signal: SentSignal,
        address: ReceiverAddress,
        ended: CompletableFuture<Unit>,
    ) = threads.order.inTurn(threads.posts) {
        try {
            val delivery = sends.deliver(address, rest.document, signal)
            if (signal.kind == BACK) waiting(rest.pdf).went(Awaited.of(signal, SendWay.SENDING).key, delivery)
        } finally {
            ended.complete(Unit)
        }
    }

    companion object {
        /** The app's own. */
        fun of(
            context: Context,
            receiver: () -> ReceiverAddress?,
        ) = ChatTeller(
            receiver,
            InstantSend(HttpSendPost(sendThreads), AppLog::i),
            TellerThreads(SaveThread::run, sendThreads, postOrder),
        ) { waitingOf(context, it) }
    }
}

/** The kinds of tap the receiver said it takes beyond the old ones, while the app runs. */
internal object ReceiverKinds {
    /** Null until its first answer. */
    @Volatile
    var known: Set<String>? = null
}
