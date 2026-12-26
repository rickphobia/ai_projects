package com.rickphobia.ricknotes.ink

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent

/**
 * Keeps the screen from turning while the pen writes or hovers near: Android drops the strokes made while it turns.
 * The turn comes [LEFT_FOR_MS] after the pen has left, so the gap between two words doesn't let it through.
 *
 * It can't stop a turn that has already begun when the pen comes near. Main thread only, like every touch.
 */
internal class TurnHold(
    private val after: (ms: Long, task: () -> Unit) -> Unit,
    private val hold: (Boolean) -> Unit,
) {
    private var isNear = false

    /** Whether the pen writes or hovers anywhere in the window, or did so less than [LEFT_FOR_MS] ago. */
    var isHeld = false
        private set

    // Counts the times the pen came or left, so a wait that began before the last of them does nothing.
    private var changes = 0

    fun see(event: MotionEvent) {
        event.showsPenNear()?.let(::pen)
    }

    fun pen(near: Boolean) {
        if (near == isNear) return
        isNear = near
        val change = ++changes
        if (near) set(true) else after(LEFT_FOR_MS) { if (change == changes) set(false) }
    }

    /** The app is no longer in front, and may not hear the pen leave. */
    fun leave() {
        isNear = false
        changes++
        set(false)
    }

    private fun set(held: Boolean) {
        if (held == isHeld) return
        isHeld = held
        hold(held)
    }

    companion object {
        const val LEFT_FOR_MS = 2_000L

        // Android 16 ignores a request for one way up on a large screen, but obeys LOCKED: as the screen is now.
        fun of(activity: Activity): TurnHold {
            val main = Handler(Looper.getMainLooper())
            return TurnHold({ ms, task -> main.postDelayed(task, ms) }) { held ->
                activity.requestedOrientation =
                    if (held) ActivityInfo.SCREEN_ORIENTATION_LOCKED else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
}

/** Whether a pen is on the screen or near it after this event, or null if the event says nothing about a pen. */
private fun MotionEvent.showsPenNear(): Boolean? {
    val pens = (0 until pointerCount).filter { isPen(getToolType(it)) }
    if (pens.isEmpty()) return null
    return when (actionMasked) {
        MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE,
        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_MOVE,
        -> true

        // The palm may lift while the pen writes on.
        MotionEvent.ACTION_POINTER_UP -> pens.any { it != actionIndex }

        MotionEvent.ACTION_HOVER_EXIT, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> false

        else -> null
    }
}

private fun isPen(tool: Int) = tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER
