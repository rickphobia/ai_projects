package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.scratch.WritingSide
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test

class UndoSidesTest {
    private fun history() = UndoHistory(canUndo = false, canRedo = false, undo = { true }, redo = {})

    private val page = history()
    private val question = history()
    private val both = mapOf(WritingSide.PAGE to page, WritingSide.SCRATCH_PAD to question)
    private val sides = UndoSides()

    @Test
    fun `is empty while neither side shows its ink`() {
        val nothing = sides.history(emptyMap())
        assertFalse(nothing.canUndo || nothing.canRedo)
    }

    @Test
    fun `starts on the page`() = assertSame(page, sides.history(both))

    @Test
    fun `is the side used last, even with nothing to undo there`() {
        sides.used(WritingSide.SCRATCH_PAD)
        assertSame(question, sides.history(both))
        sides.used(WritingSide.PAGE)
        assertSame(page, sides.history(both))
    }

    @Test
    fun `is the only side showing, and goes back once both show`() {
        sides.used(WritingSide.SCRATCH_PAD)
        assertSame(page, sides.history(mapOf(WritingSide.PAGE to page)))
        assertSame(question, sides.history(both))
        sides.used(WritingSide.PAGE)
        assertSame(question, sides.history(mapOf(WritingSide.SCRATCH_PAD to question)))
    }
}
