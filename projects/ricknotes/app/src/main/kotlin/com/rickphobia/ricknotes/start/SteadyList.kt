package com.rickphobia.ricknotes.start

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.scratch.KeptStarts

/** The list as the window shows it: it never changes under a finger or the pen. On the main thread only. */
internal class SteadyList(
    private val nowMs: () -> Long,
) {
    /** Null while the receiver was never asked with success, and the window can't tell yet what it can do. */
    var shown by mutableStateOf<KeptStarts?>(null)
        private set

    private var isTouched = false
    private var arrived: KeptStarts? = null
    private var changedAtMs = 0L

    /** Whether a tap on the lists is meant for what is there: not when it has just moved under the finger. */
    val takesTaps: Boolean get() = nowMs() - changedAtMs !in 0 until SETTLED_AFTER_MS

    /** Shows [kept] as the window opens. */
    fun start(kept: KeptStarts?) {
        arrived = null
        shown = kept
    }

    /** Shows [now], or once nothing touches the window any more. */
    fun show(now: KeptStarts?) {
        if (isTouched) {
            arrived = now
            return
        }
        if (now?.list != shown?.list) moved()
        shown = now
    }

    /** Rows came or went. */
    fun moved() {
        changedAtMs = nowMs()
    }

    /** A finger or the pen is on the window or not. */
    fun touched(isDown: Boolean) {
        isTouched = isDown
        val waiting = arrived
        if (!isDown && waiting != null) {
            arrived = null
            show(waiting)
        }
    }

    companion object {
        /** Longer than it takes to see that something moved. */
        const val SETTLED_AFTER_MS = 600L
    }
}
