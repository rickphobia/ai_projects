package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.side
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.InkSide
import com.rickphobia.ricknotes.core.session.PasteSpot
import com.rickphobia.ricknotes.core.session.Scheduled
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class InkCopierTest {
    @get:Rule val temp = TemporaryFolder()
    private val page = PageId.ofPdfPage(0)
    private val spot = PasteSpot(page, PagePoint(200f, 200f), 595f, null)
    private val told = mutableListOf<Int>()
    private var nowMs = 100L
    private var open = true
    private val copied = CopiedInk { nowMs }
    private val pad by lazy { ScratchPad.open(temp.newFile("Week 1.pdf").toPath(), NeverSaves) }

    private object NeverSaves : Clock {
        override fun nowMs() = 1L

        override fun schedule(
            delayMs: Long,
            task: () -> Unit,
        ) = Scheduled {}
    }

    private fun side(number: Int) = pad.side(number, { open }, {})

    private lateinit var first: InkSide
    private lateinit var second: InkSide

    private fun copier(side: InkSide) = InkCopier(side, { side.takeIf { open } }, copied, told::add)

    @Before
    fun write() {
        repeat(2) { pad.newQuestion() }
        pad.add(1, stroke("a"))
        first = side(1)
        second = side(2)
    }

    private fun stroke(id: String) =
        Stroke(
            StrokeId(id),
            page,
            Tool.PEN,
            -1,
            2f,
            1L,
            listOf(StrokePoint(10f, 10f, 1f, 0), StrokePoint(50f, 60f, 1f, 9)),
        )

    @Test
    fun `cut ink is faint until it is pasted, and pasted again it is a copy`() {
        copier(first).cut(setOf(StrokeId("a")))
        assertEquals(setOf(StrokeId("a")), copied.leaving)

        assertEquals(1, copier(second).paste(spot)?.size)
        assertTrue(copied.leaving.isEmpty())
        assertTrue(pad.question(1).strokes.isEmpty())

        assertNotNull(copier(second).paste(spot))
        assertEquals(2, pad.question(2).strokes.size)
        assertEquals(listOf(R.string.ink_cut), told)
    }

    @Test
    fun `another Cut or a Copy makes faint ink normal again`() {
        pad.add(1, stroke("b"))
        copier(first).cut(setOf(StrokeId("a")))
        copier(first).cut(setOf(StrokeId("b")))
        assertEquals(setOf(StrokeId("b")), copied.leaving)
        copier(first).copy(setOf(StrokeId("a")))
        assertTrue(copied.leaving.isEmpty())
        assertEquals(2, pad.question(1).strokes.size)
    }

    @Test
    fun `Undo gives up a Cut only where it was made and when it was last`() {
        copier(first).cut(setOf(StrokeId("a")))
        assertFalse(copied.giveUp(second))
        assertTrue(copied.canGiveUp(first))
        assertTrue(copied.giveUp(first))
        assertFalse(copied.canGiveUp(first))
        assertTrue(copied.leaving.isEmpty())
        assertTrue("it can still be pasted", copied.isThere)

        copier(first).cut(setOf(StrokeId("a")))
        pad.add(1, stroke("b"))
        assertFalse(copied.canGiveUp(first))
    }

    @Test
    fun `it says what it couldn't do`() {
        assertNull(copier(second).paste(spot))
        copier(first).copy(setOf(StrokeId("gone")))
        assertFalse(copied.isThere)
        copier(first).cut(setOf(StrokeId("a")), missesPicture = true)
        open = false
        assertNull(copier(second).paste(spot))
        assertEquals(listOf(R.string.ink_not_pasted, R.string.ink_cut_only, R.string.ink_not_pasted), told)
        assertEquals("still waiting to be pasted", setOf(StrokeId("a")), copied.leaving)
    }

    @Test
    fun `a paste from a closed Document says that its ink stays there`() {
        InkCopier(first, { null }, copied, told::add).cut(setOf(StrokeId("a")))
        assertNotNull(copier(second).paste(spot))
        assertEquals(R.string.cut_ink_stays, told.last())
        assertEquals(1, pad.question(1).strokes.size)
    }

    @Test
    fun `what was copied last is what Paste is about`() {
        assertFalse(copied.isNewerThan(0))
        copier(first).copy(setOf(StrokeId("a")))
        assertTrue(copied.isNewerThan(99))
        assertFalse(copied.isNewerThan(101))
        copied.drop()
        assertFalse(copied.isThere)
    }
}
