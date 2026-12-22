package com.rickphobia.ricknotes.ink

import android.view.MotionEvent
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Tells a view the pen writes on whether a pen came down on it. While a palm rests on the view, Compose
 * sends it every event whole, also for a pen that taps the toolbar, the Lasso menu or the other Pane.
 * Only Compose knows what each touch landed on, so [modifier] goes on the view and notes it.
 */
internal class PenLandings {
    private var landedHere = true

    val modifier =
        Modifier.pointerInput(this) {
            awaitPointerEventScope {
                while (true) {
                    // The first pass, so this is known before Compose sends the view the same event.
                    val touches = awaitPointerEvent(PointerEventPass.Initial).changes
                    landedHere = touches.any { it.changedToDownIgnoreConsumed() }
                }
            }
        }

    /** Whether [event] is a pen coming down on something else. */
    fun elsewhere(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val lands = action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN
        return lands && !landedHere && event.getToolType(event.actionIndex) == MotionEvent.TOOL_TYPE_STYLUS
    }
}
