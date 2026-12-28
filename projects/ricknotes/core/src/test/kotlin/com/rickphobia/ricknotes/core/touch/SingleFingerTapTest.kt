package com.rickphobia.ricknotes.core.touch

import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.touch.PointerKind.FINGER
import com.rickphobia.ricknotes.core.touch.PointerKind.PEN
import com.rickphobia.ricknotes.core.touch.TouchPhase.CANCEL
import com.rickphobia.ricknotes.core.touch.TouchPhase.CANCEL_ALL
import com.rickphobia.ricknotes.core.touch.TouchPhase.DOWN
import com.rickphobia.ricknotes.core.touch.TouchPhase.HOVER
import com.rickphobia.ricknotes.core.touch.TouchPhase.HOVER_EXIT
import com.rickphobia.ricknotes.core.touch.TouchPhase.MOVE
import com.rickphobia.ricknotes.core.touch.TouchPhase.UP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests [TouchInterpreter.tapAt] for one-finger taps and every gesture that must not count as one. */
class SingleFingerTapTest {
    private var interpreter = TouchInterpreter(FingerGestures(), TouchThresholds(), PX_PER_MM)
    private var clock = 0L

    private fun withGestures(gestures: FingerGestures) {
        interpreter = TouchInterpreter(gestures, TouchThresholds(), PX_PER_MM)
    }

    private fun nextFrame(): Long {
        clock += FRAME_MS
        return clock
    }

    private fun pen(
        phase: TouchPhase,
        x: Float,
        y: Float,
    ) = interpreter.handle(TouchEvent(PEN_ID, PEN, phase, x, y, 0.5f, 0f, nextFrame()))

    private fun finger(
        id: Int,
        phase: TouchPhase,
        x: Float,
        y: Float,
        contactPx: Float = FINGERTIP_PX,
    ) = interpreter.handle(TouchEvent(id, FINGER, phase, x, y, 1f, contactPx, nextFrame()))

    @Test
    fun `one finger tapping reports tapAt on lift and clears it on the next event`() {
        assertEquals(TouchAction.ScrollStart, finger(1, DOWN, 200f, 300f))
        assertNull(interpreter.tapAt)

        assertEquals(TouchAction.ScrollEnd, finger(1, UP, 205f, 302f))
        assertEquals(ScreenPoint(205f, 302f), interpreter.tapAt)

        // The next event clears tapAt.
        finger(1, DOWN, 205f, 302f)
        assertNull(interpreter.tapAt)
    }

    @Test
    fun `with Finger erase on a one-finger tap still reports tapAt and ends as EndErase`() {
        withGestures(FingerGestures(fingerErase = true))

        assertEquals(TouchAction.StartErase(1, 200f, 300f), finger(1, DOWN, 200f, 300f))
        assertNull(interpreter.tapAt)

        assertEquals(TouchAction.EndErase(1), finger(1, UP, 200f, 300f))
        assertEquals(ScreenPoint(200f, 300f), interpreter.tapAt)

        finger(1, DOWN, 200f, 300f)
        assertNull(interpreter.tapAt)
    }

    @Test
    fun `a scroll is not a tap`() {
        finger(1, DOWN, 200f, 300f)
        finger(1, MOVE, 200f, 300f + 4 * PX_PER_MM)

        assertEquals(TouchAction.ScrollEnd, finger(1, UP, 200f, 300f + 4 * PX_PER_MM))
        assertNull(interpreter.tapAt)
    }

    @Test
    fun `a pinch is not a tap`() {
        finger(1, DOWN, 100f, 300f)
        finger(2, DOWN, 300f, 300f)
        finger(2, MOVE, 500f, 300f)
        finger(2, UP, 500f, 300f)
        assertNull(interpreter.tapAt)

        finger(1, UP, 100f, 300f)
        assertNull(interpreter.tapAt)
    }

    @Test
    fun `two and three finger taps are not one-finger taps`() {
        for (gestures in listOf(FingerGestures(), FingerGestures(twoFingerTapUndo = true, threeFingerTapRedo = true))) {
            withGestures(gestures)
            finger(1, DOWN, 100f, 300f)
            finger(2, DOWN, 300f, 300f)
            finger(1, UP, 100f, 300f)
            assertNull(interpreter.tapAt)
            finger(2, UP, 300f, 300f)
            assertNull(interpreter.tapAt)

            finger(1, DOWN, 100f, 300f)
            finger(2, DOWN, 300f, 300f)
            finger(3, DOWN, 500f, 300f)
            finger(1, UP, 100f, 300f)
            finger(2, UP, 300f, 300f)
            assertNull(interpreter.tapAt)
            finger(3, UP, 500f, 300f)
            assertNull(interpreter.tapAt)
        }
    }

    @Test
    fun `a finger held longer than 300 ms is not a tap`() {
        finger(1, DOWN, 200f, 300f)
        clock += 310L

        assertEquals(TouchAction.ScrollEnd, finger(1, UP, 200f, 300f))
        assertNull(interpreter.tapAt)
    }

    @Test
    fun `a palm-wide touch is not a tap`() {
        assertTrue(finger(1, DOWN, 200f, 300f, contactPx = PALM_PX) is TouchAction.Reject)
        finger(1, UP, 200f, 300f, contactPx = PALM_PX)
        assertNull(interpreter.tapAt)
    }

    @Test
    fun `a finger within the pen lockout is not a tap`() {
        pen(HOVER, 10f, 20f)
        pen(HOVER_EXIT, 10f, 20f)
        clock += 200L

        assertTrue(finger(1, DOWN, 200f, 300f) is TouchAction.Reject)
        finger(1, UP, 200f, 300f)
        assertNull(interpreter.tapAt)

        // After the lockout expires, a tap counts again.
        clock += 1_000L
        finger(1, DOWN, 200f, 300f)
        finger(1, UP, 200f, 300f)
        assertEquals(ScreenPoint(200f, 300f), interpreter.tapAt)
    }

    @Test
    fun `a finger tapping beside a resting palm does not count, even if the palm lifts first`() {
        assertTrue(finger(1, DOWN, 600f, 600f, contactPx = PALM_PX) is TouchAction.Reject)
        finger(2, DOWN, 200f, 300f)
        finger(1, UP, 600f, 600f, contactPx = PALM_PX)
        finger(2, UP, 200f, 300f)
        assertNull(interpreter.tapAt)

        // After both lift, the next clean tap counts.
        finger(3, DOWN, 200f, 300f)
        finger(3, UP, 200f, 300f)
        assertEquals(ScreenPoint(200f, 300f), interpreter.tapAt)
    }

    @Test
    fun `a palm landing during a finger tap spoils tapAt even if the palm lifts first`() {
        finger(1, DOWN, 200f, 300f)
        assertTrue(finger(2, DOWN, 600f, 600f, contactPx = PALM_PX) is TouchAction.Reject)
        finger(2, UP, 600f, 600f, contactPx = PALM_PX)
        finger(1, UP, 200f, 300f)
        assertNull(interpreter.tapAt)
    }

    @Test
    fun `a finger tapping beside a resting palm is not a tap with Finger erase on either`() {
        withGestures(FingerGestures(fingerErase = true))
        assertTrue(finger(1, DOWN, 600f, 600f, contactPx = PALM_PX) is TouchAction.Reject)
        assertEquals(TouchAction.StartErase(2, 200f, 300f), finger(2, DOWN, 200f, 300f))
        assertEquals(TouchAction.EndErase(2), finger(2, UP, 200f, 300f))
        assertNull(interpreter.tapAt)
    }

    @Test
    fun `cancel and cancel all are not taps`() {
        finger(1, DOWN, 200f, 300f)
        finger(1, CANCEL, 200f, 300f)
        assertNull(interpreter.tapAt)

        finger(1, DOWN, 200f, 300f)
        interpreter.handle(TouchEvent(0, FINGER, CANCEL_ALL, 0f, 0f, 1f, 0f, nextFrame()))
        assertNull(interpreter.tapAt)

        // After cancel all, a fresh finger tap counts again.
        finger(1, DOWN, 200f, 300f)
        finger(1, UP, 200f, 300f)
        assertEquals(ScreenPoint(200f, 300f), interpreter.tapAt)
    }

    private companion object {
        const val PEN_ID = 0
        const val FRAME_MS = 8L
        const val PX_PER_MM = 10f
        const val FINGERTIP_PX = 8 * PX_PER_MM
        const val PALM_PX = 25 * PX_PER_MM
    }
}
