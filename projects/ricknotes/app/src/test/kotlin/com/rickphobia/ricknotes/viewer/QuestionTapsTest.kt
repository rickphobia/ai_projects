package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.touch.FingerGestures
import com.rickphobia.ricknotes.core.touch.PointerKind
import com.rickphobia.ricknotes.core.touch.TouchAction
import com.rickphobia.ricknotes.core.touch.TouchPhase
import org.junit.Assert.assertEquals
import org.junit.Test

/** Two- and three-finger taps on a Question, and what is no tap. */
class QuestionTapsTest : FingersOnQuestion() {
    @Test
    fun `with the switches off a tap does nothing`() {
        tap(1, 2)
        tap(1, 2, 3)
        assertEquals(emptyList<TouchAction>(), taps)
    }

    @Test
    fun `each tap has its own switch, and moves and turns nothing`() {
        gestures = FingerGestures(twoFingerTapUndo = true)
        tap(1, 2)
        tap(1, 2, 3)
        assertEquals(listOf<TouchAction>(TouchAction.Undo), taps)
        assertEquals(QuestionPlace(), place)
        assertEquals(emptyList<Int>(), turns)
    }

    @Test
    fun `a three-finger tap redoes`() {
        gestures = FingerGestures(threeFingerTapRedo = true)
        tap(1, 2, 3)
        tap(1, 2)
        assertEquals(listOf<TouchAction>(TouchAction.Redo), taps)
    }

    @Test
    fun `a pinch or two fingers that move are no tap`() {
        gestures = BOTH
        pinchTo(2f)
        twoFingersUp()
        assertEquals(emptyList<TouchAction>(), taps)
    }

    @Test
    fun `a finger beside a palm, or two while the pen is near, are no tap`() {
        gestures = BOTH
        contactPx = 25 * PX_PER_MM
        down(5, 1000f, 580f)
        contactPx = 0f
        down(1, 500f, 300f)
        up(1, 500f, 300f)
        up(5, 1000f, 580f)
        nowMs += LONG_AFTER_MS
        event(9, PointerKind.PEN, TouchPhase.HOVER, 300f, 300f)
        tap(1, 2)
        assertEquals(emptyList<TouchAction>(), taps)
    }

    @Test
    fun `after a tap a swipe still turns, and with Finger erase on too`() {
        gestures = BOTH.copy(fingerErase = true)
        tap(1, 2)
        swipe(from = 800f, to = 500f)
        assertEquals(listOf<TouchAction>(TouchAction.Undo), taps)
        assertEquals(listOf(1), turns)
    }

    private companion object {
        val BOTH = FingerGestures(twoFingerTapUndo = true, threeFingerTapRedo = true)
    }
}
