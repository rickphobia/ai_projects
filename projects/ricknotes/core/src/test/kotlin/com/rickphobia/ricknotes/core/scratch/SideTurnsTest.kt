package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.scratch.WritingSide.PAGE
import com.rickphobia.ricknotes.core.scratch.WritingSide.SCRATCH_PAD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SideTurnsTest {
    private val turns = SideTurns()

    private fun turn(
        showing: WritingSide,
        penIsBusy: Boolean = false,
    ) = turns.turn(showing, penIsBusy)

    @Test
    fun `turns once to where what arrived belongs`() {
        assertNull(turn(PAGE))
        turns.arrived(SCRATCH_PAD, 1)
        assertEquals(SCRATCH_PAD, turn(PAGE))
        assertNull(turn(PAGE))
        turns.arrived(PAGE, 2)
        assertEquals(PAGE, turn(SCRATCH_PAD))
        assertEquals(emptySet<WritingSide>(), turns.dots)
    }

    @Test
    fun `only a dot while the student has written since the last send`() {
        turns.wrote()
        turns.arrived(PAGE, 1)
        assertNull(turn(SCRATCH_PAD))
        assertEquals(setOf(PAGE), turns.dots)
        // What came before the send doesn't turn after it: the dot told of it.
        turns.sent()
        assertNull(turn(SCRATCH_PAD))
        turns.arrived(PAGE, 2)
        assertEquals(PAGE, turn(SCRATCH_PAD))
        turns.shown(PAGE)
        assertEquals(emptySet<WritingSide>(), turns.dots)
    }

    @Test
    fun `nothing happens for the side that shows already`() {
        turns.wrote()
        turns.arrived(PAGE, 1)
        assertNull(turn(PAGE))
        assertEquals(emptySet<WritingSide>(), turns.dots)
    }

    @Test
    fun `waits for the pen to go away, and is a dot if it wrote`() {
        turns.arrived(PAGE, 1)
        assertNull(turn(SCRATCH_PAD, penIsBusy = true))
        assertEquals(emptySet<WritingSide>(), turns.dots)
        assertEquals(PAGE, turn(SCRATCH_PAD))
        turns.arrived(SCRATCH_PAD, 2)
        assertNull(turn(PAGE, penIsBusy = true))
        turns.wrote()
        assertNull(turn(PAGE, penIsBusy = true))
        assertEquals(setOf(SCRATCH_PAD), turns.dots)
    }

    @Test
    fun `of two at once the newer turns and the other is a dot, in any order`() {
        turns.arrived(SCRATCH_PAD, 1)
        turns.arrived(PAGE, 2)
        assertEquals(PAGE, turn(SCRATCH_PAD))
        assertEquals(setOf(SCRATCH_PAD), turns.dots)
        turns.shown(SCRATCH_PAD)
        turns.arrived(PAGE, 4)
        turns.arrived(SCRATCH_PAD, 3)
        assertEquals(PAGE, turn(SCRATCH_PAD))
        assertEquals(setOf(SCRATCH_PAD), turns.dots)
    }
}
