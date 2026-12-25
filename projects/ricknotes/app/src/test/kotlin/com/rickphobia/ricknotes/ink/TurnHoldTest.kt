package com.rickphobia.ricknotes.ink

import org.junit.Assert.assertEquals
import org.junit.Test

class TurnHoldTest {
    private var now = 0L
    private val waiting = mutableListOf<Pair<Long, () -> Unit>>()
    private val asked = mutableListOf<Boolean>()
    private val hold = TurnHold({ ms, task -> waiting += (now + ms) to task }) { asked += it }

    private fun pass(ms: Long) {
        now += ms
        val due = waiting.filter { it.first <= now }
        waiting -= due.toSet()
        due.forEach { it.second() }
    }

    @Test
    fun `holds from the first the pen is near, and asks once`() {
        repeat(3) { hold.pen(near = true) }
        pass(60_000)
        assertEquals(listOf(true), asked)
    }

    @Test
    fun `lets go only once the pen has been away long enough`() {
        hold.pen(near = true)
        hold.pen(near = false)
        pass(TurnHold.LEFT_FOR_MS - 1)
        assertEquals(listOf(true), asked)
        pass(1)
        assertEquals(listOf(true, false), asked)
    }

    @Test
    fun `a pen that comes back in time starts the wait anew`() {
        hold.pen(near = true)
        hold.pen(near = false)
        pass(TurnHold.LEFT_FOR_MS - 1)
        hold.pen(near = true)
        hold.pen(near = false)
        pass(TurnHold.LEFT_FOR_MS - 1)
        assertEquals(listOf(true), asked)
        pass(1)
        assertEquals(listOf(true, false), asked)
    }

    @Test
    fun `leaving the app lets go at once, and the pen holds again after it`() {
        hold.pen(near = true)
        hold.leave()
        assertEquals(listOf(true, false), asked)
        hold.pen(near = true)
        pass(60_000)
        assertEquals(listOf(true, false, true), asked)
    }

    @Test
    fun `a wait from before leaving the app doesn't let go of the next hold`() {
        hold.pen(near = true)
        hold.pen(near = false)
        hold.leave()
        hold.pen(near = true)
        pass(TurnHold.LEFT_FOR_MS)
        assertEquals(listOf(true, false, true), asked)
    }
}
