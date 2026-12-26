package com.rickphobia.ricknotes.toolbar

import android.view.KeyEvent.KEYCODE_VOLUME_DOWN
import android.view.KeyEvent.KEYCODE_VOLUME_UP
import androidx.compose.runtime.mutableStateOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EraserKeysTest {
    private val keys = EraserKeys()
    private val left = mutableStateOf(PenKind.INK)
    private val right = mutableStateOf(PenKind.INK)
    private val leftPicked = PickedKind(left)
    private val rightPicked = PickedKind(right)

    @Test
    fun `volume up erases until it is let go, and picks nothing`() {
        keys.shown(leftPicked)
        assertTrue(keys.keyDown(KEYCODE_VOLUME_UP))
        assertTrue("a held key repeats", keys.keyDown(KEYCODE_VOLUME_UP))
        assertTrue(keys.isHeld)
        assertTrue(keys.keyUp(KEYCODE_VOLUME_UP))
        assertFalse(keys.isHeld)
        assertEquals(PenKind.INK, left.value)
    }

    @Test
    fun `with no Document showing neither key is taken`() {
        assertFalse(keys.keyDown(KEYCODE_VOLUME_UP))
        assertFalse(keys.isHeld)
        assertFalse(keys.keyUp(KEYCODE_VOLUME_UP))
        assertFalse(keys.keyUp(PEN_BUTTON_PRESSED))
    }

    @Test
    fun `volume down is never taken`() {
        keys.shown(leftPicked)
        assertFalse(keys.keyDown(KEYCODE_VOLUME_DOWN))
        assertFalse(keys.keyUp(KEYCODE_VOLUME_DOWN))
        assertFalse(keys.isHeld)
    }

    @Test
    fun `volume up is let go when the last Document goes, not when one of two does`() {
        keys.shown(leftPicked)
        keys.shown(rightPicked)
        keys.keyDown(KEYCODE_VOLUME_UP)
        keys.gone(leftPicked)
        assertTrue(keys.isHeld)
        keys.gone(rightPicked)
        assertFalse(keys.isHeld)
    }

    @Test
    fun `volume up let go out of hearing doesn't leave the pen erasing`() {
        keys.shown(leftPicked)
        keys.keyDown(KEYCODE_VOLUME_UP)
        keys.release()
        assertFalse(keys.isHeld)
    }

    @Test
    fun `the pen's button picks the Eraser and then what was picked before`() {
        keys.shown(leftPicked)
        for (picked in listOf(PenKind.INK, PenKind.LASSO)) {
            left.value = picked
            assertTrue(keys.keyUp(PEN_BUTTON_PRESSED))
            assertEquals(PenKind.ERASER, left.value)
            keys.keyUp(PEN_BUTTON_PRESSED)
            assertEquals(picked, left.value)
        }
    }

    @Test
    fun `an Eraser picked in the toolbar gives way to the pen`() {
        keys.shown(leftPicked)
        left.value = PenKind.ERASER
        keys.keyUp(PEN_BUTTON_PRESSED)
        assertEquals(PenKind.INK, left.value)
    }

    @Test
    fun `the button goes back to the last pick, also one made by hand in between`() {
        keys.shown(leftPicked)
        left.value = PenKind.LASSO
        keys.keyUp(PEN_BUTTON_PRESSED)
        for (picked in listOf(PenKind.INK, PenKind.ERASER)) {
            left.value = picked
            leftPicked.note()
        }
        keys.keyUp(PEN_BUTTON_PRESSED)
        assertEquals(PenKind.INK, left.value)
    }

    @Test
    fun `two Panes switch together, also when only one had the Eraser`() {
        keys.shown(leftPicked)
        keys.shown(rightPicked)
        right.value = PenKind.ERASER
        keys.keyUp(PEN_BUTTON_PRESSED)
        assertEquals(PenKind.ERASER to PenKind.ERASER, left.value to right.value)
        keys.keyUp(PEN_BUTTON_PRESSED)
        assertEquals(PenKind.INK to PenKind.INK, left.value to right.value)
    }
}
