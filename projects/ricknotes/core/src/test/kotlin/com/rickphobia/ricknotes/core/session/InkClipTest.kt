package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.historyState
import com.rickphobia.ricknotes.core.scratch.side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class InkClipTest {
    @get:Rule val temp = TemporaryFolder()
    private val clock = FakeClock()
    private val page = PageId.ofPdfPage(0)
    private val pdf by lazy { temp.newFile("Week 1.pdf").toPath() }
    private val session by lazy { DocumentSession.open(pdf, 2, clock) }
    private val pad by lazy { ScratchPad.open(pdf, clock).also { it.newQuestion() } }
    private var pageShown = true
    private val pages by lazy { session.side({ pageShown }, {}) }
    private val question by lazy { pad.side(1, { true }, {}) }

    private fun stroke(
        id: String,
        x: Float,
        y: Float,
        colour: PenColour = PenColour.BLUE,
    ) = Stroke(
        StrokeId(id),
        page,
        Tool.PEN,
        colour.argb,
        2f,
        77L,
        listOf(StrokePoint(x, y, 0.3f, 0), StrokePoint(x + 20, y + 10, 0.9f, 8)),
    )

    private fun spot(
        x: Float,
        y: Float,
        height: Float? = 842f,
        on: PageId = page,
    ) = PasteSpot(on, PagePoint(x, y), 595f, height)

    private fun cut(
        from: InkSide,
        vararg ids: String,
    ) = checkNotNull(InkClip.cut(from, ids.map(::StrokeId).toSet()) { from })

    @Test
    fun `a copy is the same ink apart from its place and ID, and one undo step`() {
        val original = stroke("a", 100f, 100f)
        session.addStroke(original)
        val clip = checkNotNull(InkClip.copy(pages, setOf(StrokeId("a"))))

        val pasted = checkNotNull(clip.pasteOn(question, spot(210f, 305f, null))).strokes.single()

        assertEquals(listOf(pasted), pad.question(1).strokes)
        assertFalse(pasted.id == original.id)
        val back = pasted.movedBy(PageOffset(-100f, -200f)).copy(id = original.id)
        assertEquals(original, back)
        assertEquals(listOf(original), session.strokes)
        assertTrue(pad.undo(1))
        assertTrue(pad.question(1).strokes.isEmpty())
        assertTrue(pad.redo(1))
        assertEquals(listOf(pasted), pad.question(1).strokes)
    }

    @Test
    fun `a paste stays on the page, and only ink too wide for it gets smaller`() {
        session.addStroke(stroke("a", 300f, 300f))
        val clip = checkNotNull(InkClip.copy(pages, setOf(StrokeId("a"))))
        val corner = checkNotNull(clip.pasteOn(pages, spot(0f, 0f))).strokes
        assertEquals(PageRect(0f, 0f, 22f, 12f), boundsOf(corner))

        val wide = stroke("wide", 0f, 1500f).copy(points = listOf(point(1f, 1500f), point(1189f, 1500f)))
        session.addStroke(wide)
        val narrow = checkNotNull(InkClip.copy(pages, setOf(StrokeId("wide"))))
        val box = checkNotNull(boundsOf(checkNotNull(narrow.pasteOn(pages, spot(500f, 842f))).strokes))
        assertEquals(0f, box.left, 0.01f)
        assertEquals(595f, box.right, 0.01f)
        assertEquals(842f, box.bottom, 0.01f)
    }

    private fun point(
        x: Float,
        y: Float,
    ) = StrokePoint(x, y, 1f, 0)

    @Test
    fun `a Question grows for a paste near its bottom`() {
        session.addStroke(stroke("a", 100f, 100f))
        val before = pad.question(1).heightPt
        checkNotNull(InkClip.copy(pages, setOf(StrokeId("a")))).pasteOn(question, spot(100f, before, null))
        assertTrue(pad.question(1).heightPt > before)
    }

    @Test
    fun `a Cut stays until it is pasted, and one Undo on either side takes both halves back`() {
        for (undo in listOf({ session.undo() }, { pad.undo(1) })) {
            val id = "cut-${session.strokes.size}"
            session.addStroke(stroke(id, 100f, 100f))
            val before = session.strokes
            val questionBefore = pad.question(1).strokes
            val clip = cut(pages, id)
            assertEquals(before, session.strokes)

            clip.pasteOn(question, spot(200f, 200f, null))
            assertEquals(before.size - 1, session.strokes.size)
            assertEquals(questionBefore.size + 1, pad.question(1).strokes.size)

            assertTrue(undo())
            assertEquals(before, session.strokes)
            assertEquals(questionBefore, pad.question(1).strokes)
        }
    }

    @Test
    fun `Redo on either side makes both halves again`() {
        for (redo in listOf({ session.redo() }, { pad.redo(1) })) {
            val id = "cut-${pad.question(1).strokes.size}"
            session.addStroke(stroke(id, 100f, 100f))
            cut(pages, id).pasteOn(question, spot(200f, 200f, null))
            val after = session.strokes to pad.question(1).strokes
            session.undo()
            assertTrue(redo())
            assertEquals(after, session.strokes to pad.question(1).strokes)
        }
    }

    @Test
    fun `Undo from the old side works after the pasted ink was moved, and leaves no empty step`() {
        session.addStroke(stroke("a", 100f, 100f))
        pad.add(1, stroke("own", 10f, 10f))
        val pasted = checkNotNull(cut(pages, "a").pasteOn(question, spot(200f, 200f, null))).strokes
        pad.edit(1, pasted.ids(), StrokeEdit.Move(PageOffset(5f, 5f)))

        assertTrue(session.undo())

        assertEquals(listOf(stroke("own", 10f, 10f)), pad.question(1).strokes)
        assertEquals(listOf(stroke("a", 100f, 100f)), session.strokes)
        assertTrue(pad.undo(1))
        assertTrue("the next Undo is his own stroke", pad.question(1).strokes.isEmpty())
    }

    @Test
    fun `writing after an Undo ends the Redo on both sides`() {
        session.addStroke(stroke("a", 100f, 100f))
        cut(pages, "a").pasteOn(question, spot(200f, 200f, null))
        session.undo()
        assertTrue(session.canRedo)
        pad.add(1, stroke("new", 10f, 10f))
        assertFalse(session.canRedo)
        assertFalse(session.redo())
        assertEquals(listOf(stroke("a", 100f, 100f)), session.strokes)
    }

    @Test
    fun `with the old side closed, Undo changes neither side`() {
        session.addStroke(stroke("a", 100f, 100f))
        cut(pages, "a").pasteOn(question, spot(200f, 200f, null))
        val after = pad.question(1).strokes
        pageShown = false

        assertFalse(pad.undo(1))

        assertTrue("so the app can say why", pad.historyState(1).canUndo)
        assertEquals(after, pad.question(1).strokes)
        assertTrue(session.strokes.isEmpty())
    }

    @Test
    fun `a paste with the old side closed leaves the ink there and says so`() {
        session.addStroke(stroke("a", 100f, 100f))
        val clip = checkNotNull(InkClip.cut(pages, setOf(StrokeId("a"))) { null })
        assertTrue(checkNotNull(clip.pasteOn(question, spot(200f, 200f, null))).staysBehind)
        assertEquals(1, session.strokes.size)
        assertEquals(1, pad.question(1).strokes.size)
    }

    @Test
    fun `a Cut pasted in the same Document is one step in one history`() {
        session.addStroke(stroke("a", 100f, 100f))
        session.addStroke(stroke("b", 100f, 200f))
        val before = session.strokes
        val second = PageId.ofPdfPage(1)
        val pasted = checkNotNull(cut(pages, "a").pasteOn(pages, spot(200f, 200f, on = second))).strokes
        assertEquals(listOf(before[1]) + pasted, session.strokes)
        assertEquals(second, pasted.single().pageId)
        session.undo()
        assertEquals(before, session.strokes)
    }

    @Test
    fun `cut ink is pasted as it is by then, and still there if he deleted it meanwhile`() {
        session.addStroke(stroke("a", 100f, 100f))
        val clip = cut(pages, "a")
        session.editStrokes(clip.leaving, StrokeEdit.Recolour(PenColour.GREEN))
        val green = checkNotNull(clip.pasteOn(question, spot(200f, 200f, null))).strokes.single()
        assertEquals(PenColour.GREEN.argb, green.colourArgb)

        session.addStroke(stroke("b", 100f, 100f))
        val other = cut(pages, "b")
        session.eraseStrokes(other.leaving)
        val pasted = checkNotNull(other.pasteOn(question, spot(200f, 200f, null)))
        assertFalse(pasted.staysBehind)
        assertEquals(1, pasted.strokes.size)
    }

    @Test
    fun `nothing is pasted on a page that is gone, or brought back to one`() {
        val inserted = checkNotNull(session.insertPageAfter(page, PageBackground.BLANK)).id
        session.addStroke(stroke("a", 100f, 100f).copy(pageId = inserted))
        val clip = cut(pages, "a")
        clip.pasteOn(question, spot(200f, 200f, null))
        session.removePage(inserted)

        assertFalse(pad.undo(1))
        assertEquals(1, pad.question(1).strokes.size)
        assertNull(clip.asCopy().pasteOn(pages, spot(1f, 1f, on = inserted)))
        assertTrue(session.strokes.isEmpty())
    }

    @Test
    fun `pasted red ink is no mistake to offer`() {
        pad.add(1, stroke("red", 10f, 10f, PenColour.RED))
        val pasted = checkNotNull(cut(question, "red").pasteOn(pages, spot(200f, 200f))).strokes
        assertEquals(pasted.ids(), session.hiddenStrokes)
        session.undo()
        assertTrue(session.hiddenStrokes.isEmpty())
    }

    @Test
    fun `only an Undo right after the Cut gives it up`() {
        session.addStroke(stroke("a", 100f, 100f))
        val clip = cut(pages, "a")
        assertTrue(clip.isLastOn(pages))
        assertFalse(clip.isLastOn(question))
        session.addStroke(stroke("b", 1f, 1f))
        assertFalse(clip.isLastOn(pages))
        session.undo()
        assertTrue(clip.isLastOn(pages))
        assertTrue(clip.asCopy().leaving.isEmpty())
    }

    @Test
    fun `nothing is taken of ink that isn't there`() {
        assertNull(InkClip.copy(pages, setOf(StrokeId("gone"))))
        assertNotNull(session)
    }
}
