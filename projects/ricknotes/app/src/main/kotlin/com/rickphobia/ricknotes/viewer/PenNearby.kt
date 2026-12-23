package com.rickphobia.ricknotes.viewer

import android.os.SystemClock
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput

/** Whether the pen is at work on what [modifier] is on. It only watches, and takes no event from anything. */
internal class PenNearby(
    private val liftedForMs: Long = LIFTED_FOR_MS,
    private val nowMs: () -> Long = SystemClock::uptimeMillis,
) {
    private var down = false
    private var lastMs: Long? = null

    /** On the page, or near it so lately that the next stroke is likely on its way. */
    val isBusy: Boolean get() = down || lastMs?.let { nowMs() - it < liftedForMs } == true

    fun seen(isDown: Boolean) {
        down = isDown
        lastMs = nowMs()
    }

    val modifier: Modifier =
        Modifier.pointerInput(this) {
            try {
                awaitPointerEventScope {
                    while (true) {
                        val pens = awaitPointerEvent(PointerEventPass.Initial).changes.filter { it.isPen() }
                        if (pens.isNotEmpty()) seen(pens.any { it.pressed })
                    }
                }
            } finally {
                down = false
            }
        }

    companion object {
        const val LIFTED_FOR_MS = 2_000L
    }
}

internal fun PointerInputChange.isPen() = type == PointerType.Stylus || type == PointerType.Eraser
