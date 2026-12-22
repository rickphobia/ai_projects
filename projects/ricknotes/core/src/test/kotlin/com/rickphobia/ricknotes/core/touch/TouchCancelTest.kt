package com.rickphobia.ricknotes.core.touch

import com.rickphobia.ricknotes.core.touch.PointerKind.FINGER
import com.rickphobia.ricknotes.core.touch.PointerKind.PEN
import com.rickphobia.ricknotes.core.touch.TouchPhase.CANCEL
import com.rickphobia.ricknotes.core.touch.TouchPhase.CANCEL_ALL
import com.rickphobia.ricknotes.core.touch.TouchPhase.DOWN
import com.rickphobia.ricknotes.core.touch.TouchPhase.HOVER
import com.rickphobia.ricknotes.core.touch.TouchPhase.MOVE
import com.rickphobia.ricknotes.core.touch.TouchPhase.UP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is left of a gesture after Android cancels all of it, or one touch in it. */
class TouchCancelTest {
    private var interpreter = TouchInterpreter(FingerGestures(), TouchThresholds(), PX_PER_MM)
    private var clock = 0L

    // Each event comes one frame after the one before.
    private fun nextFrame(): Long {
        clock += FRAME_MS
        return clock
    }

    private fun pen(
        phase: TouchPhase,
        x: Float,
        y: Float,
    ) = interpreter.handle(TouchEvent(PEN_ID, PEN, phase, x, y, 1f, 0f, nextFrame()))

    private fun finger(
        id: Int,
        phase: TouchPhase,
        x: Float,
        y: Float,
        contactPx: Float = 0f,
    ) = interpreter.handle(TouchEvent(id, FINGER, phase, x, y, 1f, contactPx, nextFrame()))

    /** Android takes the whole gesture away. All the event says is that it happened. */
    private fun cancelAll() = interpreter.handle(TouchEvent(0, FINGER, CANCEL_ALL, 0f, 0f, 1f, 0f, nextFrame()))

    @Test
    fun `fingers scroll again once the lockout after a cancelled pen is over`() {
        pen(DOWN, 10f, 20f)
        assertEquals(TouchAction.CancelStroke(PEN_ID), cancelAll())

        assertTrue("still locked out", finger(1, DOWN, 300f, 300f) is TouchAction.Reject)
        finger(1, UP, 300f, 300f)
        clock += LONG_AFTER_MS
        assertEquals(TouchAction.ScrollStart, finger(1, DOWN, 300f, 300f))
    }

    @Test
    fun `a cancel with Finger erase on erases nothing, whichever finger was erasing`() {
        interpreter = TouchInterpreter(FingerGestures(fingerErase = true), TouchThresholds(), PX_PER_MM)
        finger(1, DOWN, 100f, 500f)

        assertEquals(TouchAction.CancelErase(1), cancelAll())
        assertEquals(TouchAction.StartErase(1, 100f, 500f), finger(1, DOWN, 100f, 500f))
    }

    @Test
    fun `a palm down when the gesture is cancelled doesn't reject the next finger`() {
        finger(1, DOWN, 100f, 500f, contactPx = PALM_PX)

        assertEquals(TouchAction.Ignore, cancelAll())
        assertEquals(TouchAction.ScrollStart, finger(1, DOWN, 300f, 300f))
    }

    @Test
    fun `a cancel while the pen only hovers leaves fingers locked out`() {
        finger(1, DOWN, 100f, 500f)
        pen(HOVER, 10f, 20f)
        cancelAll()
        clock += LONG_AFTER_MS

        assertTrue(finger(1, DOWN, 300f, 300f) is TouchAction.Reject)
    }

    @Test
    fun `a palm cancelled on its own doesn't cut the pen's stroke`() {
        pen(DOWN, 10f, 20f)
        finger(1, DOWN, 500f, 500f)

        assertEquals(TouchAction.Ignore, finger(1, CANCEL, 500f, 500f))
        assertEquals(TouchAction.ExtendStroke(PEN_ID, 12f, 22f), pen(MOVE, 12f, 22f))
        assertEquals(TouchAction.EndStroke(PEN_ID), pen(UP, 12f, 22f))
    }

    private companion object {
        const val PEN_ID = 0
        const val FRAME_MS = 8L
        const val PX_PER_MM = 10f
        const val PALM_PX = 25 * PX_PER_MM

        // Well past the lockout after the pen.
        const val LONG_AFTER_MS = 1_000L
    }
}
