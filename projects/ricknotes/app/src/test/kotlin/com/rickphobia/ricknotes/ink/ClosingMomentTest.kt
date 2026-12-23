package com.rickphobia.ricknotes.ink

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClosingMomentTest {
    private var nowMs = 5_000L
    private val moment = ClosingMoment { nowMs }

    @Test
    fun `not between the tap that turns the page and the new page`() {
        tap()
        assertFalse(moment.isNow)

        val drawn = moment.pageCame()
        assertFalse("the new page isn't drawn", moment.isNow)

        drawn()

        assertTrue(moment.isNow)
    }

    @Test
    fun `not between the strokes on the new page`() {
        tap()
        moment.pageCame()()
        moment.touched(lifted = false)
        assertFalse(moment.isNow)
        moment.touched(lifted = true)
        nowMs += QUIET_MS - 1
        assertFalse(moment.isNow)

        nowMs += 1

        assertTrue(moment.isNow)
    }

    @Test
    fun `not once the next tap came before the page was drawn`() {
        val drawn = moment.pageCame()
        tap()
        drawn()

        assertFalse(moment.isNow)
    }

    @Test
    fun `not under a pen held still`() {
        moment.touched(lifted = false)
        nowMs += 10 * QUIET_MS

        assertFalse(moment.isNow)
    }

    @Test
    fun `at once before anything touched the screen`() = assertTrue(moment.isNow)

    private fun tap() {
        moment.touched(lifted = false)
        moment.touched(lifted = true)
    }
}
