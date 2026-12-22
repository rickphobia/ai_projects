package com.rickphobia.ricknotes.ink

import android.app.Activity
import android.app.Instrumentation
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent

internal const val FRAME_MS = 16L

/** One pen or finger on the screen, in window pixels. */
internal data class Touch(
    val id: Int,
    val toolType: Int,
    val x: Float,
    val y: Float,
)

internal val PALM = Touch(0, MotionEvent.TOOL_TYPE_FINGER, 1200f, 1000f)

internal fun pen(
    x: Float,
    y: Float = 500f,
) = Touch(1, MotionEvent.TOOL_TYPE_STYLUS, x, y)

/** A `POINTER_DOWN` or `POINTER_UP` [action] for the pointer at [index]. */
internal fun pointerAction(
    action: Int,
    index: Int,
) = action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)

/** Sends touch events through the window of [activity], as Android would, one a frame. */
internal class WindowTouches(
    private val instrumentation: Instrumentation,
    private val activity: Activity,
) {
    private var downMs = 0L

    fun send(
        action: Int,
        vararg touches: Touch,
        flags: Int = 0,
    ) {
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) downMs = now
        val properties =
            Array(touches.size) { index ->
                MotionEvent.PointerProperties().apply {
                    id = touches[index].id
                    toolType = touches[index].toolType
                }
            }
        val coordinates =
            Array(touches.size) { index ->
                MotionEvent.PointerCoords().apply {
                    x = touches[index].x
                    y = touches[index].y
                    pressure = 1f
                }
            }
        val source = InputDevice.SOURCE_TOUCHSCREEN or InputDevice.SOURCE_STYLUS
        val event =
            MotionEvent.obtain(
                downMs,
                now,
                action,
                touches.size,
                properties,
                coordinates,
                0,
                0,
                1f,
                1f,
                0,
                0,
                source,
                flags,
            )
        instrumentation.runOnMainSync { activity.window.decorView.dispatchTouchEvent(event) }
        event.recycle()
        SystemClock.sleep(FRAME_MS)
    }
}
