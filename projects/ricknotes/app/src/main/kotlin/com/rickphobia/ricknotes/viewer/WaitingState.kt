package com.rickphobia.ricknotes.viewer

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.scratch.Awaited
import com.rickphobia.ricknotes.core.scratch.AwaitedAnswers
import com.rickphobia.ricknotes.core.scratch.Delivery
import com.rickphobia.ricknotes.core.scratch.HearsReceiver
import com.rickphobia.ricknotes.core.scratch.ItemAbout
import com.rickphobia.ricknotes.core.scratch.ReceivedItems
import com.rickphobia.ricknotes.core.scratch.SendWay
import com.rickphobia.ricknotes.core.scratch.TapKey
import com.rickphobia.ricknotes.core.scratch.TapState
import com.rickphobia.ricknotes.core.scratch.WaitingLine
import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

// By Document, while the app runs: both Panes show one line, and a turned screen shows it at once.
private val waitingByDocument = ConcurrentHashMap<String, WaitingState>()

internal fun waitingOf(
    context: Context,
    path: String,
): WaitingState =
    waitingByDocument.getOrPut(path) {
        val pdf = File(path).toPath()
        val received = ReceivedItems(receivedFolder(context).toPath(), pdf)
        WaitingState(
            AwaitedAnswers(pdf, received, System::currentTimeMillis) { AppLog.w("trouble with the waiting line", it) },
        )
    }

/** The Document at [path] has another name now, or its name another Document. The file it left goes along. */
internal fun forgetWaiting(path: String) {
    waitingByDocument.remove(path)
}

/** The line that says what became of the last Done, Stuck, Next, Ask, Start, Stop or Back on one Document. */
internal class WaitingState(
    private val answers: AwaitedAnswers,
    private val nowMs: () -> Long = System::currentTimeMillis,
) : HearsReceiver {
    /** Null while nothing waits. */
    var line by mutableStateOf<WaitingLine?>(null)
        private set

    /** The marker of [tap] is on disk. Any thread but the main one may tell, here and below. */
    fun tapped(tap: Awaited) = change { answers.tapped(tap) }

    fun went(
        key: TapKey,
        delivery: Delivery,
    ) = change {
        answers.went(
            key,
            when (delivery) {
                Delivery.DELIVERED -> SendWay.SENT
                Delivery.TOO_BIG -> SendWay.TOO_BIG
                Delivery.NOT_DELIVERED -> SendWay.BY_SYNC
            },
        )
    }

    /** A tap of this [kind] has no marker: the student has to tap again. */
    fun notSent(
        kind: String,
        questionId: Int? = null,
        pageNumber: Int? = null,
        about: ItemAbout? = null,
    ) = change { answers.tapped(Awaited(kind, nowMs(), questionId, pageNumber, SendWay.FAILED, about = about)) }

    override fun coming(
        replies: Map<Int, Int>,
        sends: Map<TapKey, TapState>?,
    ) = answers.coming(replies, sends)

    override fun answered(sends: Map<TapKey, TapState>?) = change { answers.answered(sends) }

    override fun silent() = change { answers.silent() }

    /** Looks for answers. Also what lets the minutes go on, so it is called every few seconds. */
    suspend fun look() = withContext(Dispatchers.IO) { change { answers.look() } }

    /** What is known now of the Start of [timestamp], or null when it no longer waits. Not on the main thread. */
    fun startState(timestamp: Long): TapState? {
        change { answers.look() }
        return answers.startState(timestamp)
    }

    /** The student tapped the line away. */
    fun hide(key: TapKey) = sendThreads.execute { change { answers.hide(key) } }

    // One at a time, so an older line never replaces a newer one.
    @Synchronized
    private fun change(what: () -> Unit) {
        what()
        line = answers.line()
    }
}
