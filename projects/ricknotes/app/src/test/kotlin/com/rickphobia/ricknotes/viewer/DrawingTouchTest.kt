package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.viewer.DrawingTouch.Owner
import org.junit.Assert.assertEquals
import org.junit.Test

class DrawingTouchTest {
    private val touch = DrawingTouch(slopPx = 10f)

    @Test
    fun `on the machine the page has the finger, whichever way it goes`() {
        val id = touch.down(50f, 50f)
        touch.moved(50f, 90f)
        assertEquals("the page hasn't answered yet", Owner.UNDECIDED, touch.owner)
        touch.answered(id, mayScroll = false)
        assertEquals(Owner.PAGE, touch.owner)
        touch.moved(50f, 400f)
        assertEquals(Owner.PAGE, touch.owner)
    }

    @Test
    fun `beside it an up or down drag scrolls, also when the answer comes late`() {
        touch.answered(touch.down(50f, 50f), mayScroll = true)
        touch.moved(52f, 57f)
        assertEquals("not a drag yet", Owner.UNDECIDED, touch.owner)
        touch.moved(52f, 30f)
        assertEquals(Owner.PANEL, touch.owner)
        val late = touch.down(50f, 50f)
        touch.moved(50f, 90f)
        touch.answered(late, mayScroll = true)
        assertEquals(Owner.PANEL, touch.owner)
    }

    @Test
    fun `a slider keeps a sideways drag, even if it then drifts down`() {
        touch.answered(touch.down(50f, 50f), mayScroll = true)
        touch.moved(65f, 52f)
        touch.moved(70f, 200f)
        assertEquals(Owner.PAGE, touch.owner)
    }

    @Test
    fun `an answer for an earlier touch decides nothing`() {
        val before = touch.down(50f, 50f)
        touch.down(80f, 80f)
        touch.answered(before, mayScroll = false)
        assertEquals(Owner.UNDECIDED, touch.owner)
    }
}
