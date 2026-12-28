package com.rickphobia.ricknotes.viewer

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.logging.AppLog

/** Runs a task on the main thread after some ms, unless it is cancelled before. */
internal typealias Later = (Long, () -> Unit) -> Scheduled

internal val onMainThread: Later = { delayMs, task ->
    val handler = Handler(Looper.getMainLooper())
    // One object for both calls: a lambda passed twice is two Runnables, and the first would stay.
    val runnable = Runnable(task)
    handler.postDelayed(runnable, delayMs)
    Scheduled { handler.removeCallbacks(runnable) }
}

// By Document, while the app runs, so both Panes show one Undo. Touched only on the main thread.
private val stopsByDocument = mutableMapOf<String, StopState>()

internal fun stopOf(path: String): StopState = stopsByDocument.getOrPut(path) { StopState() }

/** The Stop of one Document: for [UNDO_MS] after the tap nothing is sent, and Undo takes it back. */
internal class StopState(
    private val log: (String) -> Unit = AppLog::i,
    private val later: Later = onMainThread,
) {
    private class Waiting(
        val send: () -> Unit,
        val timer: Scheduled,
    )

    private var waiting by mutableStateOf<Waiting?>(null)

    /** Whether Undo can still take it back. */
    val isStopping: Boolean get() = waiting != null

    /** Stop was tapped: [send] runs once Undo is over. A second tap changes nothing. */
    fun tap(send: () -> Unit) {
        if (waiting != null) return
        log("Stop was tapped")
        waiting = Waiting(send, later(UNDO_MS, ::settle))
    }

    fun undo() {
        if (take() != null) log("Stop was taken back")
    }

    /** Undo is over, or the student leaves the app, which may never come to the front again. */
    fun settle() {
        val sending = take() ?: return
        log("Stop goes out")
        sending.send()
    }

    private fun take() = waiting.also { it?.timer?.cancel() }.also { waiting = null }

    companion object {
        const val UNDO_MS = 5_000L
    }
}
