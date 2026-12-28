package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.export.ExportPlan
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.redink.RedMarks
import com.rickphobia.ricknotes.core.session.DocumentSession
import com.rickphobia.ricknotes.core.session.FakeClock
import com.rickphobia.ricknotes.core.session.PageOffset
import com.rickphobia.ricknotes.core.session.SaveStatus
import com.rickphobia.ricknotes.core.session.StrokeEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class ScratchPadTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Tutorial 3.pdf").toPath() }
    private val clock = FakeClock()
    private val folder get() = temp.root.resolve("Tutorial 3.pdf.scratch")

    private fun open() = ScratchPad.open(pdf, clock)

    private fun stroke(
        id: String,
        y: Float,
        colour: Int = PenColour.BLACK.argb,
    ) = Stroke(StrokeId(id), PageId.ofPdfPage(0), Tool.PEN, colour, 2f, 1L, listOf(StrokePoint(10f, y, 0.5f, 0)))

    @Test
    fun `moving and deleting a Lasso selection each take one undo and save the result`() {
        val pad = open()
        val id = pad.newQuestion()
        val outside = stroke("outside", 90f)
        pad.add(id, stroke("a", 10f))
        pad.add(id, outside)
        pad.add(id, stroke("b", 20f))
        val original = pad.question(id)
        assertTrue(pad.historyState(id).canUndo)
        val selected = setOf(StrokeId("a"), StrokeId("b"))
        assertTrue(pad.edit(id, selected, StrokeEdit.Move(PageOffset(5f, 30f))))
        val moved = pad.question(id)
        val positions = moved.strokes.map { it.points.single().run { x to y } }
        assertEquals(listOf(15f to 40f, 10f to 90f, 15f to 50f), positions)
        assertTrue(pad.erase(id, selected))
        assertEquals(listOf(outside), pad.question(id).strokes)
        pad.undo(id)
        assertEquals(moved, pad.question(id))
        pad.undo(id)
        assertEquals(original, pad.question(id))
        pad.redo(id)
        pad.saveNow()
        assertEquals(moved, open().question(id))
    }

    @Test
    fun `recolouring a Lasso selection takes one undo and is there after reopening, red too`() {
        val pad = open()
        val id = pad.newQuestion()
        pad.add(id, stroke("a", 10f))
        pad.add(id, stroke("b", 20f))
        val selected = setOf(StrokeId("a"))

        pad.edit(id, selected, StrokeEdit.Recolour(PenColour.RED))
        val colours = listOf(PenColour.RED.argb, PenColour.BLACK.argb)
        assertEquals(colours, pad.question(id).strokes.map { it.colourArgb })
        pad.undo(id)
        assertEquals(listOf(stroke("a", 10f), stroke("b", 20f)), pad.question(id).strokes)
        pad.redo(id)
        pad.saveNow()

        assertEquals(colours, open().question(id).strokes.map { it.colourArgb })
    }

    @Test
    fun `resizing a Lasso selection is one undo step and Undo gives the exact strokes back`() {
        val pad = open()
        val id = pad.newQuestion()
        val first = stroke("a", 10f)
        val second = stroke("b", 20f)
        val outside = stroke("outside", 90f)
        pad.add(id, first)
        pad.add(id, second)
        pad.add(id, outside)
        val original = pad.question(id)
        val selected = setOf(first.id, second.id)
        val resize = StrokeEdit.Resize(PagePoint(10f, 10f), 2f)

        assertFalse(pad.edit(id, selected, StrokeEdit.Resize(PagePoint(10f, 10f), 1f)))
        assertTrue(pad.edit(id, selected, resize))
        val resized = pad.question(id)
        assertEquals(
            listOf(resize.applyTo(first), resize.applyTo(second), outside),
            resized.strokes,
        )

        pad.undo(id)
        assertEquals(original, pad.question(id))
        pad.redo(id)
        assertEquals(resized, pad.question(id))
        pad.saveNow()
        assertEquals(resized, open().question(id))
    }

    @Test
    fun `opening a pad and leaving it empty saves nothing`() {
        val pad = open()
        val id = pad.newQuestion()
        assertEquals(SaveStatus.SAVED, pad.status)
        clock.advance(ScratchPad.SAVE_DELAY_MS)
        pad.saveNow()
        assertFalse(folder.exists())
        pad.add(id, stroke("first", 10f))
        pad.saveNow()
        assertEquals(listOf(pad.question(id)), ScratchStore(pdf).questions())
    }

    @Test
    fun `plus on an empty Question makes no second empty one`() {
        val pad = open()
        val one = pad.newQuestion()
        assertEquals(one, pad.emptyQuestion(one))
        pad.add(one, stroke("a", 10f))
        val two = pad.emptyQuestion(one)
        assertEquals(listOf(one, two), pad.ids)
        assertEquals(two, pad.emptyQuestion(one))
        assertEquals(listOf(one, two), pad.ids)
    }

    @Test
    fun `reopening finds the Question left, even one still empty, or the last`() {
        ScratchStore(pdf).save(Question(2, 900f, listOf(stroke("a", 10f))), 1)
        ScratchStore(pdf).save(Question(4, 900f, listOf(stroke("b", 10f))), 1)
        assertEquals(2, open().reopen(2))
        assertEquals(5, open().reopen(5))
        assertEquals(4, open().reopen(9))
        assertEquals(4, open().reopen(0))
    }

    @Test
    fun `new Questions are numbered on from the highest and start one A4 page tall`() {
        ScratchStore(pdf).save(Question(4, 900f, emptyList()), 1)
        val pad = open()
        assertEquals(listOf(4), pad.ids)
        assertEquals(5, pad.newQuestion())
        assertEquals(listOf(4, 5), pad.ids)
        assertEquals(Question(5, ScratchPad.START_HEIGHT_PT, emptyList()), pad.question(5))
        // Not saved yet, so a pad opened now numbers on from the saved Questions too.
        assertEquals(5, open().newQuestion())
    }

    @Test
    fun `each Question keeps its own undo and redo`() {
        val pad = open()
        val one = pad.newQuestion()
        val two = pad.newQuestion()
        pad.add(one, stroke("a", 10f))
        pad.add(two, stroke("b", 10f))
        pad.add(one, stroke("c", 20f))
        assertTrue(pad.undo(one))
        assertEquals(listOf("a"), pad.question(one).strokes.map { it.id.value })
        assertEquals(listOf("b"), pad.question(two).strokes.map { it.id.value })
        assertTrue(pad.historyState(one).canRedo)
        assertFalse(pad.historyState(two).canRedo)
        assertTrue(pad.redo(one))
        assertEquals(listOf("a", "c"), pad.question(one).strokes.map { it.id.value })
    }

    @Test
    fun `erase is one undo step and erasing nothing is none`() {
        val pad = open()
        val id = pad.newQuestion()
        pad.add(id, stroke("a", 10f))
        pad.add(id, stroke("b", 20f))
        assertFalse(pad.erase(id, setOf(StrokeId("missing"))))
        assertTrue(pad.erase(id, setOf(StrokeId("a"), StrokeId("b"))))
        assertTrue(pad.question(id).strokes.isEmpty())
        pad.undo(id)
        assertEquals(2, pad.question(id).strokes.size)
    }

    @Test
    fun `a stroke near the bottom grows the page and it stays grown after undo`() {
        val pad = open()
        val id = pad.newQuestion()
        pad.add(id, stroke("high", 600f))
        assertEquals(ScratchPad.START_HEIGHT_PT, pad.question(id).heightPt)
        pad.add(id, stroke("low", 700f))
        assertEquals(ScratchPad.START_HEIGHT_PT + ScratchPad.GROW_BY_PT, pad.question(id).heightPt)
        pad.undo(id)
        assertEquals(ScratchPad.START_HEIGHT_PT + ScratchPad.GROW_BY_PT, pad.question(id).heightPt)
        assertEquals(842f + 3 * 421f, ScratchPad.grownHeight(842f, 1800f))
        assertThrows(IllegalArgumentException::class.java) { ScratchPad.grownHeight(842f, Float.NaN) }
    }

    @Test
    fun `a stroke ending past the last pen move still fits the saved page`() {
        val pad = open()
        val id = pad.newQuestion()
        pad.add(id, stroke("tail", 850f))
        pad.saveNow()
        assertEquals(1263f, ScratchStore(pdf).questions().single().heightPt)
    }

    @Test
    fun `changes save after the delay and a Question three screens tall reopens whole`() {
        val pad = open()
        val id = pad.newQuestion()
        pad.add(id, stroke("deep", 3 * 842f))
        assertEquals(SaveStatus.PENDING, pad.status)
        assertFalse(Files.exists(folder.toPath().resolve("$id.json")))
        clock.advance(ScratchPad.SAVE_DELAY_MS)
        assertEquals(SaveStatus.SAVED, pad.status)
        assertEquals(listOf(pad.question(id)), ScratchStore(pdf).questions())
        assertTrue(ScratchStore(pdf).questions().single().heightPt > 3 * 842f)
    }

    @Test
    fun `saveNow writes at once and a failed save is kept and retried`() {
        val pad = open()
        val id = pad.newQuestion()
        pad.add(id, stroke("before", 5f))
        pad.saveNow()
        assertEquals(SaveStatus.SAVED, pad.status)
        // A folder where the temporary file goes makes the write fail.
        assertTrue(folder.resolve(".$id.json.tmp").mkdir())
        pad.add(id, stroke("a", 10f))
        var closed = 0
        pad.whenSaved { closed++ }
        pad.saveNow()
        assertEquals(SaveStatus.FAILED, pad.status)
        assertEquals(0, closed)
        val store = ScratchStore(pdf)

        fun savedStrokes() = store.questions().single().strokes
        assertEquals(1, savedStrokes().size)
        assertTrue(folder.resolve(".$id.json.tmp").delete())
        clock.advance(ScratchPad.RETRY_DELAY_MS)
        assertEquals(SaveStatus.SAVED, pad.status)
        assertEquals(2, savedStrokes().size)
        assertEquals(1, closed)
        pad.saveNow()
        assertEquals(1, closed)
    }

    @Test
    fun `red scratch ink never reaches the Document, its Red ink list or Export with ink`() {
        DocumentSession.open(pdf, 2, FakeClock()).apply {
            addStroke(stroke("document", 50f))
            saveNow()
        }
        val pad = open()
        val id = pad.newQuestion()
        pad.add(id, stroke("red working", 40f, PenColour.RED.argb))
        pad.saveNow()
        val session = DocumentSession.open(pdf, 2, FakeClock())
        assertEquals(listOf("document"), session.strokes.map { it.id.value })
        assertTrue(RedMarks.redInk(session.strokes).isEmpty())
        val export = ExportPlan.of(session.snapshot(), inkWanted = true) as ExportPlan.WithInk
        assertEquals(listOf("document"), export.pages.flatMap { it.strokes }.map { it.id.value })
    }
}
