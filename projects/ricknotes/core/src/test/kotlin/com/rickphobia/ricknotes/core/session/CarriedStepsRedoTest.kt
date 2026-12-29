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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CarriedStepsRedoTest {
    @get:Rule val temp = TemporaryFolder()
    private val page = PageId.ofPdfPage(0)
    private val a by lazy { document("A") }
    private val b by lazy { document("B") }
    private val c by lazy { document("C") }
    private val doc get() = checkNotNull(b.doc)
    private val pasted by lazy {
        val stroke =
            Stroke(
                StrokeId("a"),
                page,
                Tool.PEN,
                PenColour.BLUE.argb,
                2f,
                1L,
                listOf(StrokePoint(10f, 10f, 1f, 0)),
            )
        checkNotNull(a.doc).addStroke(stroke)
        b.paste(a, a.ink.ids, page, PagePoint(100f, 100f))
        b.ink.strokes.single()
    }
    private val ids get() = setOf(pasted.id)

    private fun document(name: String): CutSide {
        val session = DocumentSession.open(temp.newFile("$name.pdf").toPath(), 2, FakeClock())
        return CutSide(name, session, { session.canRedo }, session::undo, session::redo) { session.side(it, {}) }
    }

    private fun move() {
        assertTrue(doc.editStrokes(ids, StrokeEdit.Move(PageOffset(20f, 30f))))
    }

    private fun replay(side: CutSide = b) {
        assertTrue(side.undo())
        assertTrue(a.undo())
        assertTrue(a.redo())
        val before = listOf(a.ink, b.ink, c.ink)
        assertTrue(side.redo())
        val after = listOf(a.ink, b.ink, c.ink)
        assertTrue(side.undo())
        assertEquals(before, listOf(a.ink, b.ink, c.ink))
        assertTrue(side.redo())
        assertEquals(after, listOf(a.ink, b.ink, c.ink))
    }

    @Test
    fun `undo after redo erase restores the pasted stroke in drawing order`() {
        move()
        val own = pasted.copy(id = StrokeId("b"), drawnAtMs = 2L)
        doc.addStroke(own)
        doc.eraseStrokes(ids)
        replay()
        assertEquals(listOf(own), doc.strokes)
        assertTrue(b.undo())
        assertEquals(listOf(own, pasted), doc.strokes)
    }

    @Test
    fun `redo recolours at the pasted place and undo clears the red mark exclusion`() {
        move()
        assertTrue(doc.editStrokes(ids, StrokeEdit.Recolour(PenColour.RED)))
        replay()
        assertEquals(pasted.copy(colourArgb = PenColour.RED.argb), doc.strokes.single())
        assertEquals(ids, doc.hiddenStrokes)
        assertTrue(b.undo())
        assertEquals(listOf(pasted), doc.strokes)
        assertTrue(doc.hiddenStrokes.isEmpty())
    }

    @Test
    fun `redo a second move lands at its original destination`() {
        move()
        move()
        val destination = doc.strokes.single()
        replay()
        assertEquals(destination, doc.strokes.single())
    }

    @Test
    fun `redo a move between pages keeps the present colour`() {
        assertTrue(doc.editStrokes(ids, StrokeEdit.Recolour(PenColour.RED)))
        val landing = InkLanding(PageId.ofPdfPage(1), null, PageOffset(30f, 40f))
        assertTrue(b.side.move(ids, emptySet(), landing))
        val destination = doc.strokes.single().copy(colourArgb = pasted.colourArgb)
        replay()
        assertEquals(destination, doc.strokes.single())
        assertTrue(doc.hiddenStrokes.isEmpty())
    }

    @Test
    fun `redo Cut within B keeps its paste and restores the current stroke on undo`() {
        move()
        b.paste(b, InkIds(ids), page, PagePoint(300f, 300f))
        val destination = b.ink
        replay()
        assertEquals(destination, b.ink)
    }

    @Test
    fun `redo Cut to C restores the current stroke on B on undo`() {
        move()
        c.paste(b, InkIds(ids), page, PagePoint(300f, 300f))
        val destination = c.ink
        replay(c)
        assertEquals(destination, c.ink)
    }

    @Test
    fun `redo Cut from B needs only the current source page`() {
        val strokes = ids
        val inserted = checkNotNull(doc.insertPageAfter(page, PageBackground.BLANK)).id
        assertTrue(b.side.move(strokes, emptySet(), InkLanding(inserted, null, PageOffset(5f, 5f))))
        c.paste(b, InkIds(strokes), page, PagePoint(300f, 300f))
        assertTrue(a.undo())
        assertTrue(b.undo())
        assertTrue(b.pages.none { it.id == inserted })
        assertTrue(a.redo())
        assertTrue(c.canRedo())
        assertTrue(c.redo())
        assertTrue(c.undo())
        assertEquals(listOf(pasted), doc.strokes)
    }

    private fun movedPicture(): Picture {
        val image = temp.newFile("pic.png").apply { writeText("picture") }
        checkNotNull(a.doc).placePicture(image.toPath(), "png", page, PictureFrame(10f, 10f, 40f, 40f))
        b.paste(a, a.ink.ids, page, PagePoint(100f, 100f))
        val picture = doc.pictures.single()
        assertTrue(doc.reframePicture(picture.id, PictureFrame(200f, 200f, 50f, 50f)))
        return picture
    }

    @Test
    fun `undo after redo delete restores the pasted Picture`() {
        val picture = movedPicture()
        assertTrue(doc.deletePicture(picture.id))
        replay()
        assertTrue(doc.pictures.isEmpty())
        assertTrue(b.undo())
        assertEquals(listOf(picture), doc.pictures)
    }

    @Test
    fun `redo reframe uses the chosen box and undo restores the pasted Picture`() {
        val picture = movedPicture()
        assertTrue(doc.reframePicture(picture.id, PictureFrame(300f, 300f, 75f, 75f)))
        val destination = doc.pictures.single()
        replay()
        assertEquals(destination, doc.pictures.single())
        assertTrue(b.undo())
        assertEquals(listOf(picture), doc.pictures)
    }
}
