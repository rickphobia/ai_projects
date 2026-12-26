package com.rickphobia.ricknotes.ink

import android.os.SystemClock
import android.view.View
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.touch.TouchAction
import com.rickphobia.ricknotes.core.touch.TouchInterpreter
import com.rickphobia.ricknotes.core.touch.TouchThresholds

/** Tells [onHeld] where a finger is held still on [view], whose touches [touch] interprets with [thresholds]. */
internal class HeldFingerWatch(
    private val view: View,
    private val touch: TouchInterpreter,
    private val thresholds: TouchThresholds,
    private val onHeld: (ScreenPoint) -> Unit,
) {
    // A finger held still sends no event of its own, so it is asked for.
    private val check = Runnable { touch.heldFinger.at(SystemClock.uptimeMillis())?.let(onHeld) }

    /** Call with every action of [touch]. */
    fun after(action: TouchAction) {
        if (action != TouchAction.ScrollStart && action !is TouchAction.StartErase) return
        view.removeCallbacks(check)
        view.postDelayed(check, thresholds.holdMs)
    }
}
