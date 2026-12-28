package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.redink.MarkedPage
import com.rickphobia.ricknotes.core.redink.RedMarks
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

class LassoRelocateTest {
    @get:Rule val temp = TemporaryFolder()
    private val clock = FakeClock()
    private val first = PageId.ofPdfPage(0)
    private val second = PageId.ofPdfPage(1)
    private val pdf by lazy { temp.newFile("Notes.pdf").toPath() }
    private val session by lazy { DocumentSession.open(pdf, 2, clock) }
    private val side by lazy { session.side({ true }, {}) }

    private fun image(): Path = temp.newFile().toPath().also { Files.write(it, byteArrayOf(1, 2, 3)) }

    private fun stroke(
        id: String,
        x: Float,
        y: Float,
        colour: PenColour = PenColour.BLACK,
        page: PageId = first,
        drawnAtMs: Long = 1_000L,
    ) = Stroke(
        StrokeId(id),
        page,
        Tool.PEN,
        colour.argb,
        2f,
        drawnAtMs,
        listOf(StrokePoint(x, y, 0.5f, 0), StrokePoint(x + 20f, y + 10f, 0.8f, 10)),
    )

    private fun landing(
        page: PageId = second,
        dx: Float = 50f,
        dy: Float = 60f,
    ) = InkLanding(page, resize = null, offset = PageOffset(dx, dy))

    @Test
    fun `moves strokes and Pictures across pages as one undo step, keeping IDs, times and drawing order`() {
        val s1 = stroke("s1", 10f, 10f, drawnAtMs = 100L)
        val s2 = stroke("s2", 10f, 40f, drawnAtMs = 200L)
        val s3 = stroke("s3", 10f, 70f, drawnAtMs = 300L)
        session.addStroke(s1)
        session.addStroke(s2)
        session.addStroke(s3)
        val p1 = session.placePicture(image(), "png", first, PictureFrame(10f, 100f, 40f, 30f))
        val p2 = session.placePicture(image(), "png", first, PictureFrame(10f, 150f, 40f, 30f))
        val beforeStrokes = session.strokes
        val beforePictures = session.pictures

        val moved = side.move(setOf(s2.id), setOf(p1.id), landing())

        assertTrue(moved)
        assertEquals(listOf(s1.id, s2.id, s3.id), session.strokes.map(Stroke::id))
        assertEquals(listOf(p1.id, p2.id), session.pictures.map(Picture::id))
        val movedStroke = session.strokes[1]
        assertEquals(second, movedStroke.pageId)
        assertEquals(200L, movedStroke.drawnAtMs)
        assertEquals(60f, movedStroke.points.first().x, 0.01f)
        val movedPicture = session.pictures[0]
        assertEquals(second, movedPicture.pageId)
        assertEquals(60f, movedPicture.left, 0.01f)
        assertEquals(160f, movedPicture.top, 0.01f)

        assertTrue(session.undo())
        assertEquals(beforeStrokes, session.strokes)
        assertEquals(beforePictures, session.pictures)

        assertTrue(session.redo())
        assertEquals(movedStroke, session.strokes[1])
        assertEquals(movedPicture, session.pictures[0])
    }

    @Test
    fun `red marks stay right for written, hidden and made-red ink moved to another page`() {
        val written = stroke("written", 100f, 100f, PenColour.RED, drawnAtMs = 1_000L)
        val hidden = stroke("hidden", 100f, 300f, PenColour.RED, drawnAtMs = 2_000L)
        val madeRed = stroke("made-red", 100f, 500f, PenColour.BLACK, drawnAtMs = 3_000L)
        session.addStroke(written)
        session.addStroke(hidden)
        session.addStroke(madeRed)
        session.hideNotMistakes(setOf(hidden.id))
        session.editStrokes(setOf(madeRed.id), StrokeEdit.Recolour(PenColour.RED))

        val pages = listOf(MarkedPage(first, 595f, 842f), MarkedPage(second, 595f, 842f))
        val before = RedMarks.find(session.strokes, pages, nowMs = 3_600_000L, session.hiddenStrokes)
        assertEquals(listOf(first to listOf(written.id)), before.map { it.pageId to it.strokeIds })

        assertTrue(side.move(setOf(written.id, hidden.id, madeRed.id), emptySet(), landing()))

        val after = RedMarks.find(session.strokes, pages, nowMs = 3_600_000L, session.hiddenStrokes)
        assertEquals(listOf(second to listOf(written.id)), after.map { it.pageId to it.strokeIds })
        assertEquals(setOf(hidden.id, madeRed.id), session.hiddenStrokes)
    }

    @Test
    fun `returns false with no undo step when the page is gone, nothing is here, or nothing changes`() {
        val inserted = checkNotNull(session.insertPageAfter(first, PageBackground.BLANK)).id
        val s1 = stroke("s1", 10f, 10f)
        session.addStroke(s1)
        session.removePage(inserted)
        assertTrue(session.undo())
        assertTrue(session.redo())
        // Now inserted is removed; undo/redo history has one step before testing move no-ops.
        val before = session.strokes

        assertFalse(side.move(setOf(s1.id), emptySet(), landing(page = inserted)))
        assertFalse(side.move(setOf(StrokeId("missing")), emptySet(), landing()))
        assertFalse(side.move(setOf(s1.id), emptySet(), landing(page = first, dx = 0f, dy = 0f)))
        assertEquals(before, session.strokes)
        // Undo still takes back removePage, not any failed move.
        assertTrue(session.undo())
        assertTrue(session.pages.any { it.id == inserted })
    }

    @Test
    fun `saved file reopened has the moved ink and Picture on the new page once`() {
        val s1 = stroke("s1", 10f, 10f)
        session.addStroke(s1)
        val p1 = session.placePicture(image(), "png", first, PictureFrame(10f, 50f, 40f, 30f))
        assertTrue(side.move(setOf(s1.id), setOf(p1.id), landing()))
        session.saveNow()

        val reopened = DocumentSession.open(pdf, 2, clock)
        assertEquals(1, reopened.strokes.size)
        assertEquals(second, reopened.strokes.single().pageId)
        assertEquals(s1.id, reopened.strokes.single().id)
        assertEquals(1, reopened.pictures.size)
        assertEquals(second, reopened.pictures.single().pageId)
        assertEquals(p1.id, reopened.pictures.single().id)
    }

    @Test
    fun `undo of a pasted Cut from the other side works after the ink moved to another page`() {
        val pad = ScratchPad.open(pdf, clock).also { it.newQuestion() }
        val question = pad.side(1, { true }, {})
        val cut = stroke("cut", 100f, 100f)
        pad.add(1, cut)
        val clip = checkNotNull(InkClip.cut(question, setOf(cut.id)) { question })
        val pasted =
            checkNotNull(
                clip.pasteOn(side, PasteSpot(first, PagePoint(200f, 200f), 595f, 842f)),
            ).strokes
        assertTrue(side.move(pasted.ids(), emptySet(), landing(page = second)))

        assertTrue(pad.undo(1))
        assertTrue(session.strokes.isEmpty())
        assertEquals(listOf(cut), pad.question(1).strokes)
        assertFalse(session.canUndo)
    }

    @Test
    fun `moving ink pasted from a Cut then undoing twice restores the other side`() {
        val pad = ScratchPad.open(pdf, clock).also { it.newQuestion() }
        val question = pad.side(1, { true }, {})
        val cut = stroke("cut", 100f, 100f)
        pad.add(1, cut)
        val clip = checkNotNull(InkClip.cut(question, setOf(cut.id)) { question })
        val pasted =
            checkNotNull(
                clip.pasteOn(side, PasteSpot(first, PagePoint(200f, 200f), 595f, 842f)),
            ).strokes
        assertTrue(side.move(pasted.ids(), emptySet(), landing(page = second)))

        assertTrue(session.undo())
        assertEquals(first, session.strokes.single().pageId)
        assertTrue(pad.question(1).strokes.isEmpty())

        assertTrue(session.undo())
        assertTrue(session.strokes.isEmpty())
        assertEquals(listOf(cut), pad.question(1).strokes)
    }
}
