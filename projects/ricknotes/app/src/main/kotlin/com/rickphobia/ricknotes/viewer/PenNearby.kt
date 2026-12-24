package com.rickphobia.ricknotes.viewer

import android.os.SystemClock
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import com.rickphobia.ricknotes.ink.PenHold

/** Whether the pen is at work on what [modifier] is on. It only watches, and takes no event from anything. */
internal class PenNearby(
    private val liftedForMs: Long = LIFTED_FOR_MS,
    private val holdsStroke: () -> Boolean = PenHold::holdsStroke,
    private val nowMs: () -> Long = SystemClock::uptimeMillis,
) {
    private var down = false
    private var lastMs: Long? = null

    /** On the page, or near it so lately that the next stroke is likely on its way. */
    val isBusy: Boolean get() = down || lastMs?.let { nowMs() - it < liftedForMs } == true

    /** Whether nothing may open or turn by itself: also while a stroke waits for its page, in either Pane. */
    fun keepsWhatShows(): Boolean = isBusy || holdsStroke()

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

        /** Long enough for the gap between two letters, short enough to put the pen away and use a finger. */
        const val PUT_AWAY_MS = 500L
    }
}

/**
 * Keeps off what this is on a palm that rests there while the [pen] writes beside it. A touch kept
 * off once stays off until it lifts. The pen itself always works there.
 */
internal fun Modifier.palmsOff(pen: PenNearby) = keepOff(pen, penToo = false)

/** Like [palmsOff], and keeps the pen off too. */
internal fun Modifier.fingersOnly(pen: PenNearby) = keepOff(pen, penToo = true)

private fun Modifier.keepOff(
    pen: PenNearby,
    penToo: Boolean,
) = pointerInput(pen, penToo) {
    awaitPointerEventScope {
        var keptOff = false
        while (true) {
            val changes = awaitPointerEvent(PointerEventPass.Initial).changes
            if (changes.all { it.changedToDownIgnoreConsumed() }) keptOff = false
            keptOff = keptOff || pen.isBusy || (penToo && changes.any { it.isPen() })
            // Never a hover: the page the pen comes from gets that event too, and once it sees one taken, Compose
            // sends it nothing more, not even the pen's next stroke.
            val touches = changes.filter { it.pressed || it.previousPressed }
            if (keptOff) touches.filter { penToo || !it.isPen() }.forEach { it.consume() }
        }
    }
}

internal fun PointerInputChange.isPen() = type == PointerType.Stylus || type == PointerType.Eraser
