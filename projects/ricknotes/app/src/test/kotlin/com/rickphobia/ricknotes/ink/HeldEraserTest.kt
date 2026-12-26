package com.rickphobia.ricknotes.ink

import android.view.KeyEvent.KEYCODE_VOLUME_DOWN
import android.view.KeyEvent.KEYCODE_VOLUME_UP
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeldEraserTest {
    private val eraser = HeldEraser()

    @Test
    fun `volume up erases until it is let go`() {
        eraser.documentShown()
        assertTrue(eraser.keyDown(KEYCODE_VOLUME_UP))
        assertTrue("a held key repeats", eraser.keyDown(KEYCODE_VOLUME_UP))
        assertTrue(eraser.isHeld)
        assertTrue(eraser.keyUp(KEYCODE_VOLUME_UP))
        assertFalse(eraser.isHeld)
    }

    @Test
    fun `with no Document showing it is left to turn the sound up`() {
        assertFalse(eraser.keyDown(KEYCODE_VOLUME_UP))
        assertFalse(eraser.isHeld)
        assertFalse(eraser.keyUp(KEYCODE_VOLUME_UP))
    }

    @Test
    fun `volume down is never taken`() {
        eraser.documentShown()
        assertFalse(eraser.keyDown(KEYCODE_VOLUME_DOWN))
        assertFalse(eraser.keyUp(KEYCODE_VOLUME_DOWN))
        assertFalse(eraser.isHeld)
    }

    @Test
    fun `it is let go when the last Document goes, not when one of two does`() {
        eraser.documentShown()
        eraser.documentShown()
        eraser.keyDown(KEYCODE_VOLUME_UP)
        eraser.documentGone()
        assertTrue(eraser.isHeld)
        eraser.documentGone()
        assertFalse(eraser.isHeld)
    }

    @Test
    fun `a key let go out of hearing doesn't leave the pen erasing`() {
        eraser.documentShown()
        eraser.keyDown(KEYCODE_VOLUME_UP)
        eraser.release()
        assertFalse(eraser.isHeld)
    }
}
