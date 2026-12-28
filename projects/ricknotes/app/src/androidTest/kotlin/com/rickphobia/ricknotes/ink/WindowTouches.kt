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
    val touchMajor: Float = 0f,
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

private val NO_TOUCH =
    setOf(
        MotionEvent.ACTION_HOVER_ENTER,
        MotionEvent.ACTION_HOVER_MOVE,
        MotionEvent.ACTION_HOVER_EXIT,
        MotionEvent.ACTION_SCROLL,
    )

/** Sends touch, hover and wheel events through the window of [activity], as Android would, one a frame. */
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

    /** Turns a mouse's wheel one notch down over ([x], [y]). */
    fun turnWheel(
        x: Float,
        y: Float,
    ) {
        val now = SystemClock.uptimeMillis()
        val mouse = MotionEvent.PointerProperties().apply { toolType = MotionEvent.TOOL_TYPE_MOUSE }
        val at = Touch(0, MotionEvent.TOOL_TYPE_MOUSE, x, y).coordinates()
        at.setAxisValue(MotionEvent.AXIS_VSCROLL, -1f)
        val source = InputDevice.SOURCE_MOUSE
        val scroll = MotionEvent.ACTION_SCROLL
        dispatch(MotionEvent.obtain(now, now, scroll, 1, arrayOf(mouse), arrayOf(at), 0, 0, 1f, 1f, 0, 0, source, 0))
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
            val decor = activity.window.decorView
            val touches = event.actionMasked !in NO_TOUCH
            if (touches) decor.dispatchTouchEvent(event) else decor.dispatchGenericMotionEvent(event)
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
        it.touchMajor = touchMajor
    }
