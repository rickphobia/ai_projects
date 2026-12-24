package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.touch.PointerKind
import com.rickphobia.ricknotes.core.touch.TouchPhase
import org.junit.Assert.assertEquals
import org.junit.Test

/** Fingers that scroll, swipe and pinch a Question. */
class QuestionFingersTest : FingersOnQuestion() {
    @Test
    fun `a swipe turns to the next Question or the one before, at the panel's width and below`() {
        swipe(from = 800f, to = 500f)
        swipe(from = 500f, to = 800f)
        assertEquals(listOf(1, -1), turns)
        pinchTo(0.5f)
        swipe(from = 800f, to = 500f)
        assertEquals(listOf(1, -1, 1), turns)
    }

    @Test
    fun `on a wide page one finger moves it both ways and turns nothing`() {
        pinchTo(2f)
        val before = place
        down(1, 800f, 400f)
        move(1, 500f, 350f)
        up(1, 500f, 350f)
        assertEquals(before.leftPt + 300f / 4, place.leftPt, TOLERANCE)
        assertEquals(before.topPt + 50f / 4, place.topPt, TOLERANCE)
        // Not at the page's edge either.
        repeat(5) { swipe(from = 1100f, to = 100f) }
        repeat(9) { swipe(from = 100f, to = 1100f) }
        assertEquals(0f, place.leftPt, TOLERANCE)
        assertEquals(emptyList<Int>(), turns)
    }

    @Test
    fun `a pinch that ends near the panel's width settles on it, and a swipe works right after`() {
        pinchTo(1.04f)
        assertEquals(1f, place.zoom)
        assertEquals(0f, place.leftPt)
        swipe(from = 800f, to = 500f)
        assertEquals(listOf(1), turns)
        pinchTo(1.06f)
        assertEquals(1.06f, place.zoom, TOLERANCE)
        swipe(from = 800f, to = 500f)
        assertEquals(listOf(1), turns)
    }

    @Test
    fun `a pinch from below settles too`() {
        pinchTo(0.96f)
        assertEquals(1f, place.zoom)
        pinchTo(0.94f)
        assertEquals(0.94f, place.zoom, TOLERANCE)
    }

    @Test
    fun `with the zoom locked two fingers only move the page`() {
        locked = true
        pinchTo(2f)
        assertEquals(1f, place.zoom)
        twoFingersUp()
        assertEquals(50f, place.topPt, TOLERANCE)
        assertEquals(emptyList<Int>(), turns)
    }

    @Test
    fun `two fingers that move sideways together turn nothing, and the last one down scrolls on`() {
        down(1, 700f, 400f)
        down(2, 900f, 400f)
        move(1, 400f, 400f)
        move(2, 600f, 400f)
        up(2, 600f, 400f)
        move(1, 400f, 300f)
        up(1, 400f, 300f)
        assertEquals(50f, place.topPt, TOLERANCE)
        assertEquals(emptyList<Int>(), turns)
    }

    @Test
    fun `a two-finger tap moves and zooms nothing`() {
        pinchTo(2f)
        val before = place
        down(1, 700f, 400f)
        down(2, 900f, 400f)
        up(1, 700f, 400f)
        up(2, 900f, 400f)
        assertEquals(before, place)
    }

    @Test
    fun `a pen that comes during a pinch stops it, and the fingers left do nothing until they lift`() {
        down(1, 500f, 400f)
        down(2, 700f, 400f)
        move(2, 908f, 400f)
        assertEquals(2.04f, place.zoom, TOLERANCE)
        val before = place
        event(9, PointerKind.PEN, TouchPhase.DOWN, 300f, 300f)
        move(2, 1100f, 500f)
        event(9, PointerKind.PEN, TouchPhase.UP, 300f, 300f)
        nowMs += LONG_AFTER_MS
        move(2, 800f, 200f)
        up(2, 800f, 200f)
        up(1, 500f, 400f)
        assertEquals(before, place)
        twoFingersUp()
        assertEquals(before.topPt + 100f / (2 * before.zoom), place.topPt, TOLERANCE)
    }

    @Test
    fun `a pinch the pen cuts short near the panel's width settles too`() {
        down(1, 500f, 400f)
        down(2, 700f, 400f)
        move(2, 800f, 400f)
        move(2, 704f, 400f)
        assertEquals(1.02f, place.zoom, TOLERANCE)
        event(9, PointerKind.PEN, TouchPhase.HOVER, 300f, 300f)
        assertEquals(1f, place.zoom)
    }

    @Test
    fun `a palm beside a pinch changes nothing`() {
        down(1, 500f, 400f)
        down(2, 700f, 400f)
        contactPx = 25 * PX_PER_MM
        down(3, 1000f, 580f)
        move(3, 900f, 500f)
        contactPx = 0f
        assertEquals(QuestionPlace(), place)
        move(2, 900f, 400f)
        assertEquals(2f, place.zoom, TOLERANCE)
    }
}
