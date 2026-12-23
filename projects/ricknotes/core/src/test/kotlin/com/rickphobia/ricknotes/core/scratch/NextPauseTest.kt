package com.rickphobia.ricknotes.core.scratch

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NextPauseTest {
    private val pause = NextPause()

    @Test
    fun `a double tap is one Next, and 5 seconds later it can be tapped again`() {
        assertTrue(pause.tap(0))
        assertFalse(pause.tap(200))
        pause.ended(sent = true)
        assertFalse(pause.tap(NextPause.OFF_MS - 1))
        assertTrue(pause.tap(NextPause.OFF_MS))
    }

    @Test
    fun `it stays off while the last one is still on its way`() {
        pause.tap(0)
        assertTrue(pause.isOff(NextPause.OFF_MS * 2))
        pause.ended(sent = true)
        assertFalse(pause.isOff(NextPause.OFF_MS * 2))
    }

    @Test
    fun `something new turns it on, but never within a double tap`() {
        pause.arrived()
        assertTrue("what came before the tap counts for nothing", pause.tap(0) && pause.isOff(2_000))
        pause.ended(sent = true)
        pause.arrived()
        assertTrue(pause.isOff(ScratchPad.DOUBLE_TAP_MS - 1))
        assertFalse(pause.isOff(ScratchPad.DOUBLE_TAP_MS))
    }

    @Test
    fun `something new doesn't turn it on while the last one is still on its way`() {
        pause.tap(0)
        pause.arrived()
        assertTrue(pause.isOff(1_200))
        assertFalse(pause.tap(1_300))
        assertTrue(pause.isOff(NextPause.OFF_MS * 2))
        pause.ended(sent = true)
        assertFalse(pause.isOff(1_400))
    }

    @Test
    fun `one that couldn't be saved can be tapped again at once`() {
        pause.tap(0)
        pause.ended(sent = false)
        assertTrue(pause.tap(10))
    }
}
