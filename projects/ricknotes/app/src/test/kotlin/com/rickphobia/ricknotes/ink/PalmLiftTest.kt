package com.rickphobia.ricknotes.ink

import android.view.MotionEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PalmLiftTest {
    private val palmLift = PalmLift()

    private fun cut(
        action: Int,
        vararg toolTypes: Int,
        actionIndex: Int = 0,
    ) = palmLift.cutsPenShort(action, actionIndex, toolTypes.toList())

    // The events logged on the emulator when a palm that landed first lifts mid-stroke.
    @Test
    fun `a cancel straight after a palm lifts from beside the pen cuts the pen short`() {
        assertFalse(cut(MotionEvent.ACTION_DOWN, FINGER))
        assertFalse(cut(MotionEvent.ACTION_POINTER_DOWN, FINGER, PEN, actionIndex = 1))
        assertFalse(cut(MotionEvent.ACTION_MOVE, FINGER, PEN))
        assertFalse(cut(MotionEvent.ACTION_POINTER_UP, FINGER, PEN))
        assertTrue(cut(MotionEvent.ACTION_CANCEL, MotionEvent.TOOL_TYPE_UNKNOWN))
    }

    @Test
    fun `a cancel while the pen writes is a real one`() {
        cut(MotionEvent.ACTION_DOWN, PEN)
        cut(MotionEvent.ACTION_MOVE, PEN)
        assertFalse(cut(MotionEvent.ACTION_CANCEL, MotionEvent.TOOL_TYPE_UNKNOWN))
    }

    // With the pen first, Compose keeps following it, so only Android sends this cancel.
    @Test
    fun `a cancel straight after a palm that landed later lifts is a real one`() {
        cut(MotionEvent.ACTION_DOWN, PEN)
        cut(MotionEvent.ACTION_POINTER_DOWN, PEN, FINGER, actionIndex = 1)
        cut(MotionEvent.ACTION_MOVE, PEN, FINGER)
        cut(MotionEvent.ACTION_POINTER_UP, PEN, FINGER, actionIndex = 1)
        assertFalse(cut(MotionEvent.ACTION_CANCEL, MotionEvent.TOOL_TYPE_UNKNOWN))
    }

    @Test
    fun `a cancel after the pen wrote on without the palm is a real one`() {
        cut(MotionEvent.ACTION_DOWN, FINGER)
        cut(MotionEvent.ACTION_POINTER_UP, FINGER, PEN)
        cut(MotionEvent.ACTION_MOVE, PEN)
        assertFalse(cut(MotionEvent.ACTION_CANCEL, MotionEvent.TOOL_TYPE_UNKNOWN))
    }

    @Test
    fun `a cancel after the pen lifted and left the palm is a real one`() {
        cut(MotionEvent.ACTION_DOWN, FINGER)
        cut(MotionEvent.ACTION_POINTER_UP, FINGER, PEN, actionIndex = 1)
        assertFalse(cut(MotionEvent.ACTION_CANCEL, MotionEvent.TOOL_TYPE_UNKNOWN))
    }

    private companion object {
        const val PEN = MotionEvent.TOOL_TYPE_STYLUS
        const val FINGER = MotionEvent.TOOL_TYPE_FINGER
    }
}
