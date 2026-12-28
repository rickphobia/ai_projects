package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Path

/** The files after every task of the save thread when a carried Cut is undone and redone. */
class CarriedCutOnDiskTest {
    @get:Rule val temp = TemporaryFolder()
    private val inner = FakeClock()
    private var look: () -> Unit = {}
    private val clock =
        object : Clock {
            override fun nowMs() = inner.nowMs()

            override fun schedule(
                delayMs: Long,
                task: () -> Unit,
            ) = inner.schedule(delayMs) {
                task()
                look()
            }
        }
    private val page = PageId.ofPdfPage(0)

    private fun stroke(
        id: String,
        time: Long,
    ) = Stroke(
        StrokeId(id),
        page,
        Tool.PEN,
        -1,
        2f,
        time,
        listOf(StrokePoint(10f, 10f, 1f, 0), StrokePoint(50f, 60f, 1f, 9)),
    )

    private fun onDisk(pdf: Path): List<Stroke> =
        InkFileStore(pdf)
            .load()
            .second
            ?.strokes
            .orEmpty()

    private fun settle() = inner.advance(60_000)

    private fun cutPaste(
        from: InkSide,
        to: InkSide,
        stroke: Stroke,
        at: PagePoint = PagePoint(200f, 200f),
    ): Stroke {
        val clip = checkNotNull(InkClip.cut(from, setOf(stroke.id)) { from })
        return checkNotNull(clip.pasteOn(to, PasteSpot(page, at, 595f, 842f))).strokes.single()
    }

    @Test
    fun `A to B to B keeps the ink in at least one file at every task during Undo and Redos`() {
        val pdfs = listOf("A.pdf", "B.pdf").map { temp.newFile(it).toPath() }
        val (a, b) = pdfs.map { DocumentSession.open(it, 1, clock) }
        val (sideA, sideB) = listOf(a, b).map { it.side({ true }, {}) }
        val original = stroke("a", 42L)
        a.addStroke(original)
        settle()
        val onB = cutPaste(sideA, sideB, original)
        val moved = cutPaste(sideB, sideB, onB, PagePoint(300f, 300f))
        settle()

        var looked = 0
        look = {
            looked++
            val times = pdfs.flatMap(::onDisk).map { it.drawnAtMs }
            assertTrue("A->B->B: ink missing at look $looked", 42L in times)
        }
        val steps = listOf(a::undo, b::redo, b::redo)
        for (step in steps) {
            assertTrue(step())
            look()
            settle()
            assertEquals(a.strokes, onDisk(pdfs[0]))
            assertEquals(b.strokes, onDisk(pdfs[1]))
            assertEquals(listOf(SaveStatus.SAVED, SaveStatus.SAVED), listOf(a.status, b.status))
        }
        look = {}
        assertTrue(looked > steps.size)
        assertEquals(listOf(moved), b.strokes)
    }

    @Test
    fun `A to B to C keeps the ink in at least one file at every task during Undo and Redos`() {
        val pdfs = listOf("A.pdf", "B.pdf", "C.pdf").map { temp.newFile(it).toPath() }
        val (a, b, c) = pdfs.map { DocumentSession.open(it, 1, clock) }
        val (sideA, sideB, sideC) = listOf(a, b, c).map { it.side({ true }, {}) }
        val original = stroke("a", 99L)
        a.addStroke(original)
        settle()
        val onB = cutPaste(sideA, sideB, original)
        val onC = cutPaste(sideB, sideC, onB)
        settle()

        var looked = 0
        look = {
            looked++
            val times = pdfs.flatMap(::onDisk).map { it.drawnAtMs }
            assertTrue("A->B->C: ink missing at look $looked", 99L in times)
        }
        val steps = listOf(a::undo, a::redo, c::redo)
        for (step in steps) {
            assertTrue(step())
            look()
            settle()
            assertEquals(a.strokes, onDisk(pdfs[0]))
            assertEquals(b.strokes, onDisk(pdfs[1]))
            assertEquals(c.strokes, onDisk(pdfs[2]))
            assertEquals(
                listOf(SaveStatus.SAVED, SaveStatus.SAVED, SaveStatus.SAVED),
                listOf(a.status, b.status, c.status),
            )
        }
        look = {}
        assertTrue(looked > steps.size)
        assertEquals(listOf(onC), c.strokes)
    }
}
