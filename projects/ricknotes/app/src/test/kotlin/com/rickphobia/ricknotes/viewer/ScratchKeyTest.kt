package com.rickphobia.ricknotes.viewer

import android.view.KeyEvent
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScratchKeyTest {
    @Test
    fun `digits send Done from highest to lowest confidence then Stuck`() {
        val keys = KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_5
        val sends = keys.map { scratchKey(it, panelOpen = true, textFocused = false, repeatCount = 0) }
        assertEquals(
            listOf(ScratchSend.SURE, ScratchSend.FAIRLY_SURE, ScratchSend.UNSURE, ScratchSend.GUESS, ScratchSend.STUCK),
            sends,
        )
    }

    @Test
    fun `only the initial press in an open panel outside a text field sends`() {
        val key = KeyEvent.KEYCODE_2
        assertNull(scratchKey(key, panelOpen = false, textFocused = false, repeatCount = 0))
        assertNull(scratchKey(key, panelOpen = true, textFocused = true, repeatCount = 0))
        assertNull(scratchKey(key, panelOpen = true, textFocused = false, repeatCount = 1))
        assertNull(scratchKey(KeyEvent.KEYCODE_6, panelOpen = true, textFocused = false, repeatCount = 0))
    }
}
