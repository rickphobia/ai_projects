package com.rickphobia.ricknotes.panes

import android.view.KeyEvent
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// Android's KeyEvent is a stub here: KeyShortcutsOnDeviceTest presses real keys.
class KeyShortcutsTest {
    @Test
    fun `digits send Done from highest to lowest confidence then Stuck`() {
        val sends = (KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_5).map { scratchKey(it, repeatCount = 0) }
        assertEquals(
            listOf(ScratchSend.SURE, ScratchSend.FAIRLY_SURE, ScratchSend.UNSURE, ScratchSend.GUESS, ScratchSend.STUCK),
            sends,
        )
    }

    @Test
    fun `other keys and a held key send nothing`() {
        assertNull(scratchKey(KeyEvent.KEYCODE_0, repeatCount = 0))
        assertNull(scratchKey(KeyEvent.KEYCODE_6, repeatCount = 0))
        assertNull(scratchKey(KeyEvent.KEYCODE_2, repeatCount = 1))
    }
}
