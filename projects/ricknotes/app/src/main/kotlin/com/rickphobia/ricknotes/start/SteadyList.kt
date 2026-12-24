package com.rickphobia.ricknotes.start

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.scratch.KeptStarts
import com.rickphobia.ricknotes.core.scratch.StartsList

/**
 * The list as the window shows it: neither what is in it nor its order changes under a finger or the pen.
 * On the main thread only.
 */
internal class SteadyList(
    private val nowMs: () -> Long,
) {
    private data class View(
        val kept: KeptStarts?,
        val first: String?,
    ) {
        val rows get() = kept?.list?.startingWith(first)
    }

    private var view by mutableStateOf(View(null, null))

    /** Null while the receiver was never asked with success, and the window can't tell yet what it can do. */
    val shown: KeptStarts? get() = view.kept

    /** The entries of [shown], those of the course to start with first. */
    val rows: StartsList? get() = view.rows

    private var isTouched = false
    private var arrived: View? = null
    private var changedAtMs = 0L

    /** Whether a tap on the lists is meant for what is there: not when it has just moved under the finger. */
    val takesTaps: Boolean get() = nowMs() - changedAtMs !in 0 until SETTLED_AFTER_MS

    /** Shows [kept] as the window opens. */
    fun start(kept: KeptStarts?) {
        arrived = null
        // A window that closes under a finger never hears that it lifted.
        isTouched = false
        view = view.copy(kept = kept)
    }

    /** Shows [now], or once nothing touches the window any more. */
    fun show(now: KeptStarts?) = change((arrived ?: view).copy(kept = now))

    /** Puts the entries of the course in [folder] first, or once nothing touches the window any more. */
    fun startWith(folder: String) = change((arrived ?: view).copy(first = folder))

    private fun change(to: View) {
        if (isTouched) {
            arrived = to
            return
        }
        if (to.rows != view.rows) moved()
        view = to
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
            change(waiting)
        }
    }

    companion object {
        /** Longer than it takes to see that something moved. */
        const val SETTLED_AFTER_MS = 600L
    }
}
