package com.rickphobia.ricknotes.core.touch

import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.touch.PointerKind.FINGER
import com.rickphobia.ricknotes.core.touch.PointerKind.PEN
import com.rickphobia.ricknotes.core.touch.TouchPhase.DOWN
import com.rickphobia.ricknotes.core.touch.TouchPhase.HOVER
import com.rickphobia.ricknotes.core.touch.TouchPhase.MOVE
import com.rickphobia.ricknotes.core.touch.TouchPhase.UP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** When a finger kept still on the page counts as held, to offer Paste there. */
class HeldFingerTest {
    private var interpreter = TouchInterpreter(FingerGestures(), TouchThresholds(), PX_PER_MM)

    private fun touch(
        phase: TouchPhase,
        atMs: Long,
        x: Float = 100f,
        id: Int = 1,
        kind: PointerKind = FINGER,
    ) = interpreter.handle(TouchEvent(id, kind, phase, x, 500f, 1f, contactPx = 0f, atMs))

    @Test
    fun `one finger kept still is held where it is, once it has been long enough`() {
        touch(DOWN, 1_000)
        touch(MOVE, 1_100, x = 110f)

        assertNull("too soon", interpreter.heldFinger.at(1_499))
        assertEquals(ScreenPoint(110f, 500f), interpreter.heldFinger.at(1_500))
        assertEquals("it can still scroll", TouchAction.Scroll(90f, 0f, 1_600), touch(MOVE, 1_600, x = 200f))
    }

    @Test
    fun `a finger that scrolled, even back to where it was, isn't held`() {
        touch(DOWN, 1_000)
        touch(MOVE, 1_100, x = 200f)
        touch(MOVE, 1_200, x = 100f)

        assertNull(interpreter.heldFinger.at(1_600))
    }

    @Test
    fun `a finger that lifted, or came down again since, isn't held`() {
        touch(DOWN, 1_000)
        touch(UP, 1_200)
        assertNull(interpreter.heldFinger.at(1_500))

        touch(DOWN, 1_300)
        assertNull(interpreter.heldFinger.at(1_500))
    }

    @Test
    fun `two fingers aren't held, nor the one left when the other lifts`() {
        touch(DOWN, 1_000)
        touch(DOWN, 1_010, x = 300f, id = 2)
        assertNull(interpreter.heldFinger.at(1_600))

        touch(UP, 1_700, x = 300f, id = 2)
        assertNull(interpreter.heldFinger.at(2_500))
    }

    @Test
    fun `a finger resting while the pen is near or writes isn't held`() {
        touch(DOWN, 1_000)
        touch(HOVER, 1_400, id = 9, kind = PEN)
        assertNull("hovering", interpreter.heldFinger.at(1_500))

        touch(DOWN, 1_550, id = 9, kind = PEN)
        assertNull("writing", interpreter.heldFinger.at(3_000))
    }

    @Test
    fun `a finger resting beside a pen's short tap isn't held once the pen has gone`() {
        touch(DOWN, 1_000)
        touch(DOWN, 1_005, id = 9, kind = PEN)
        touch(UP, 1_010, id = 9, kind = PEN)

        assertNull(interpreter.heldFinger.at(1_600))
    }

    @Test
    fun `a palm isn't held, nor a finger that spreads into one`() {
        interpreter.handle(TouchEvent(1, FINGER, DOWN, 100f, 500f, 1f, PALM_PX, 1_000))
        assertNull(interpreter.heldFinger.at(1_600))
        touch(UP, 1_700)

        touch(DOWN, 2_000)
        interpreter.handle(TouchEvent(1, FINGER, MOVE, 100f, 500f, 1f, PALM_PX, 2_100))
        assertNull(interpreter.heldFinger.at(2_600))
    }

    @Test
    fun `with Finger erase on a still finger is held, and scrolls once its erase is called off`() {
        interpreter = TouchInterpreter(FingerGestures(fingerErase = true), TouchThresholds(), PX_PER_MM)
        assertEquals(TouchAction.StartErase(1, 100f, 500f), touch(DOWN, 1_000))

        assertEquals(ScreenPoint(100f, 500f), interpreter.heldFinger.at(1_500))
        assertEquals(TouchAction.CancelErase(1), interpreter.callOffErase())
        assertEquals(TouchAction.Scroll(100f, 0f, 1_600), touch(MOVE, 1_600, x = 200f))
        assertEquals(TouchAction.ScrollEnd, touch(UP, 1_700, x = 200f))
    }

    @Test
    fun `with Finger erase on a finger that rubs isn't held, and one held for nothing goes on erasing`() {
        interpreter = TouchInterpreter(FingerGestures(fingerErase = true), TouchThresholds(), PX_PER_MM)
        touch(DOWN, 1_000)
        interpreter.heldFinger.at(1_500)
        assertEquals(TouchAction.ExtendErase(1, 200f, 500f), touch(MOVE, 1_600, x = 200f))

        assertNull(interpreter.heldFinger.at(2_000))
    }

    private companion object {
        const val PX_PER_MM = 10f
        const val PALM_PX = 200f
    }
}
