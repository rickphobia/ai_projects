package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.touch.FingerGestures
import com.rickphobia.ricknotes.core.touch.PointerKind
import com.rickphobia.ricknotes.core.touch.TouchAction
import com.rickphobia.ricknotes.core.touch.TouchEvent
import com.rickphobia.ricknotes.core.touch.TouchInterpreter
import com.rickphobia.ricknotes.core.touch.TouchPhase
import com.rickphobia.ricknotes.core.touch.TouchThresholds
import com.rickphobia.ricknotes.ink.TouchNavigation
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which touches on the pages turn to another Chapter, from the touches on. */
class SwipeToTurnTest {
    private val turns = mutableListOf<Int>()
    private val pages = Pages()
    private var zoom = 1f
    private var nowMs = 0L
    private var contactPx = 0f
    private var gestures = FingerGestures()
    private val touch by lazy { TouchInterpreter(gestures, TouchThresholds(), PX_PER_MM) }
    private val swipe = SwipeToTurn(pages, PX_PER_MM, { zoom }, turns::add)

    @Test
    fun `a sideways swipe turns once, and the pages still hear of it`() {
        drag(dx = -200f)
        drag(dx = 200f)
        assertEquals(listOf(1, -1), turns)
        assertEquals("moved by", 0f, pages.across)
        assertEquals("scrolls that ended", 2, pages.ends)
    }

    @Test
    fun `a short one, a steep one and a scroll turn nothing`() {
        drag(dx = 110f)
        drag(dx = 200f, dy = 210f)
        drag(dx = 0f, dy = -600f)
        assertEquals(emptyList<Int>(), turns)
        drag(dx = 130f, dy = 120f)
        assertEquals("just enough", listOf(-1), turns)
    }

    @Test
    fun `there and back again turns nothing`() {
        event(1, TouchPhase.DOWN, 500f)
        event(1, TouchPhase.MOVE, 900f)
        event(1, TouchPhase.MOVE, 520f)
        event(1, TouchPhase.UP, 520f)
        assertEquals(emptyList<Int>(), turns)
    }

    @Test
    fun `on pages wider than the screen a finger only moves them`() {
        zoom = 1.06f
        drag(dx = 400f)
        assertEquals(emptyList<Int>(), turns)
        zoom = 1.04f
        drag(dx = 400f)
        zoom = 0.5f
        drag(dx = 400f)
        assertEquals(listOf(-1, -1), turns)
    }

    @Test
    fun `two fingers turn nothing, nor does the one left down`() {
        event(1, TouchPhase.DOWN, 500f)
        event(2, TouchPhase.DOWN, 900f)
        event(1, TouchPhase.MOVE, 300f)
        event(2, TouchPhase.MOVE, 700f)
        event(2, TouchPhase.UP, 700f)
        event(1, TouchPhase.MOVE, 100f)
        event(1, TouchPhase.UP, 100f)
        assertEquals(emptyList<Int>(), turns)
    }

    @Test
    fun `a hand that rests while the pen writes turns nothing when it slides off later`() {
        event(1, TouchPhase.DOWN, 500f)
        event(9, TouchPhase.HOVER, 300f, PointerKind.PEN)
        event(9, TouchPhase.HOVER_EXIT, 300f, PointerKind.PEN)
        nowMs += 1_000
        event(1, TouchPhase.MOVE, 800f)
        event(1, TouchPhase.UP, 800f)
        assertEquals(emptyList<Int>(), turns)
        drag(dx = 200f)
        assertEquals("the next swipe", listOf(-1), turns)
    }

    @Test
    fun `a palm turns nothing`() {
        contactPx = 25 * PX_PER_MM
        drag(dx = 400f)
        contactPx = 0f
        assertEquals(emptyList<Int>(), turns)
    }

    @Test
    fun `with Finger erase on one finger erases instead`() {
        gestures = FingerGestures(fingerErase = true)
        drag(dx = 400f)
        assertEquals(emptyList<Int>(), turns)
    }

    private fun drag(
        dx: Float,
        dy: Float = 0f,
    ) {
        event(1, TouchPhase.DOWN, 1000f)
        event(1, TouchPhase.MOVE, 1000f + dx / 2, y = 1000f + dy / 2)
        event(1, TouchPhase.MOVE, 1000f + dx, y = 1000f + dy)
        event(1, TouchPhase.UP, 1000f + dx, y = 1000f + dy)
        nowMs += 1_000
    }

    // As the ink layer does with each touch.
    private fun event(
        id: Int,
        phase: TouchPhase,
        x: Float,
        kind: PointerKind = PointerKind.FINGER,
        y: Float = 1000f,
    ) {
        nowMs += 8
        if (kind == PointerKind.PEN) swipe.penSeen()
        when (val action = touch.handle(TouchEvent(id, kind, phase, x, y, 1f, contactPx, nowMs))) {
            TouchAction.ScrollStart -> {
                swipe.stop()
            }

            is TouchAction.Scroll -> {
                swipe.scroll(action)
            }

            is TouchAction.Pinch -> {
                swipe.pinch(action)
            }

            TouchAction.ScrollEnd -> {
                swipe.scrollEnd()
            }

            else -> {}
        }
    }

    private class Pages : TouchNavigation {
        var across = 0f
        var ends = 0

        override fun stop() = Unit

        override fun scroll(action: TouchAction.Scroll) {
            across += action.dx
        }

        override fun pinch(action: TouchAction.Pinch) = Unit

        override fun scrollEnd() {
            ends++
        }
    }

    private companion object {
        const val PX_PER_MM = 10f
    }
}
