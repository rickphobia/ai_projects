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
        then: () -> Unit = {},
    ) = dispatch(event(action, touches, flags), then)

    /** Sends one move that brings all of [path], as Android batches a fast pen's points between two frames. */
    fun sendBatched(path: List<Touch>) {
        val move = event(MotionEvent.ACTION_MOVE, arrayOf(path.first()), flags = 0)
        for (touch in path.drop(1)) move.addBatch(move.eventTime + 1, arrayOf(touch.coordinates()), 0)
        dispatch(move)
    }

    /** A whole gesture so fast that Android brings all of [path] after its first point in one move. */
    fun sendFast(path: List<Touch>) {
        send(MotionEvent.ACTION_DOWN, path.first())
        sendBatched(path.drop(1))
        send(MotionEvent.ACTION_UP, path.last())
    }

    private fun event(
        action: Int,
        touches: Array<out Touch>,
        flags: Int,
    ): MotionEvent {
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) downMs = now
        val properties =
            Array(touches.size) { index ->
                MotionEvent.PointerProperties().apply {
                    id = touches[index].id
                    toolType = touches[index].toolType
                }
            }
        val coordinates = Array(touches.size) { index -> touches[index].coordinates() }
        val source = InputDevice.SOURCE_TOUCHSCREEN or InputDevice.SOURCE_STYLUS
        return MotionEvent.obtain(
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
    }

    // [then] runs before the next frame, so before anything the touch changed is drawn.
    private fun dispatch(
        event: MotionEvent,
        then: () -> Unit = {},
    ) {
        instrumentation.runOnMainSync {
            activity.window.decorView.dispatchTouchEvent(event)
            then()
        }
        event.recycle()
        SystemClock.sleep(FRAME_MS)
    }
}

private fun Touch.coordinates() =
    MotionEvent.PointerCoords().also {
        it.x = x
        it.y = y
        it.pressure = 1f
    }
