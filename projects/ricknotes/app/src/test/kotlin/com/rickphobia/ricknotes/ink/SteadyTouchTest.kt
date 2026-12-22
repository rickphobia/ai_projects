package com.rickphobia.ricknotes.ink

import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class SteadyTouchTest {
    private val firstTool = FirstTool()

    private fun shown(vararg events: Pair<Int, Int>) = events.map { (action, tool) -> firstTool.shown(action, tool) }

    // The first pointer of each event logged on the emulator when a palm that landed first lifts mid-stroke.
    @Test
    fun `the first pointer stays a finger when the palm lifts and leaves the pen`() {
        val shown =
            shown(
                MotionEvent.ACTION_DOWN to FINGER,
                MotionEvent.ACTION_POINTER_DOWN to FINGER,
                MotionEvent.ACTION_MOVE to FINGER,
                MotionEvent.ACTION_POINTER_UP to FINGER,
                MotionEvent.ACTION_MOVE to PEN,
                MotionEvent.ACTION_UP to PEN,
            )
        assertEquals(List(6) { FINGER }, shown)
    }

    @Test
    fun `the first pointer stays a pen when the pen lifts and leaves the palm`() {
        val shown =
            shown(
                MotionEvent.ACTION_DOWN to PEN,
                MotionEvent.ACTION_POINTER_DOWN to PEN,
                MotionEvent.ACTION_POINTER_UP to PEN,
                MotionEvent.ACTION_MOVE to FINGER,
                MotionEvent.ACTION_UP to FINGER,
            )
        assertEquals(List(5) { PEN }, shown)
    }

    @Test
    fun `the next gesture begins with its own tool`() {
        shown(MotionEvent.ACTION_DOWN to FINGER, MotionEvent.ACTION_UP to PEN)
        assertEquals(listOf(PEN, PEN), shown(MotionEvent.ACTION_DOWN to PEN, MotionEvent.ACTION_MOVE to PEN))
    }

    private companion object {
        const val PEN = MotionEvent.TOOL_TYPE_STYLUS
        const val FINGER = MotionEvent.TOOL_TYPE_FINGER
    }
}
