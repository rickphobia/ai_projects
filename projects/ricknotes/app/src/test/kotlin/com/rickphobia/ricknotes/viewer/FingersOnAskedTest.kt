package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.scratch.AskedLink
import com.rickphobia.ricknotes.core.touch.FingerGestures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fingers on a Question that answers a question of the study chat, 500 points tall: its band ends at 240 pixels. */
class FingersOnAskedTest : FingersOnQuestion() {
    init {
        asked = AskedLink(1000, headPt = 500f)
        gestures = FingerGestures()
    }

    private fun drag(
        from: Float,
        to: Float,
    ) {
        down(1, 300f, from)
        move(1, 300f, (from + to) / 2)
        move(1, 300f, to)
        up(1, 300f, to)
        nowMs += LONG_AFTER_MS
    }

    @Test
    fun `a finger moves the band it came down on, also once it is over the other`() {
        drag(from = 200f, to = 20f)
        assertTrue("the question moved: $askedPlace", askedPlace.topPt > 0)
        assertEquals(QuestionPlace(), place)
        val asked = askedPlace
        drag(from = 500f, to = 100f)
        assertTrue("the working moved: $place", place.topPt > 500)
        assertEquals(asked, askedPlace)
    }

    @Test
    fun `a swipe on the question turns to the next one`() {
        down(1, 900f, 100f)
        move(1, 600f, 100f)
        up(1, 300f, 100f)
        assertEquals(listOf(1), turns)
    }
}
