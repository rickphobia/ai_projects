package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.inkfile.InkFileCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CarriedPageRemovalTest {
    @get:Rule val temp = TemporaryFolder()
    private val page = PageId.ofPdfPage(0)
    private val a by lazy { DocumentSession.open(temp.newFile("A.pdf").toPath(), 1, FakeClock()) }
    private val b by lazy {
        val notebook = InkFile.empty(1).copy(notebook = PageBackground.BLANK)
        temp.newFile("B.pdf.ink.json").writeText(InkFileCodec.encode(notebook))
        DocumentSession.open(temp.newFile("B.pdf").toPath(), 1, FakeClock())
    }
    private val from by lazy { a.side({ true }, {}) }
    private val to by lazy { b.side({ true }, {}) }

    @Test
    fun `redo removal takes the stroke previously moved off the page`() = replay()

    @Test
    fun `redo removal takes the stroke previously erased`() = replay(erase = true)

    @Test
    fun `redo removal takes the Picture previously moved off the page`() = replay(picture = true)

    @Test
    fun `redo removal takes ink on the first page of a Chapter`() = replay(chapter = true)

    private fun replay(
        erase: Boolean = false,
        picture: Boolean = false,
        chapter: Boolean = false,
    ) {
        val inserted = if (chapter) b.addChapter() else checkNotNull(b.addNotebookPage(listOf(page)))
        if (chapter) checkNotNull(b.addNotebookPage(listOf(inserted.id)))
        if (picture) {
            val image = temp.newFile("pic.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            a.placePicture(image.toPath(), "png", page, PictureFrame(10f, 10f, 40f, 40f))
        } else {
            a.addStroke(Stroke(StrokeId("a"), page, Tool.PEN, -1, 2f, 1L, listOf(StrokePoint(10f, 10f, 1f, 0))))
        }
        val original = InkPiece(a.strokes, a.pictures)
        val clip = checkNotNull(InkClip.cut(from, original.ids.strokes, original.ids.pictures) { from })
        val spot = PasteSpot(inserted.id, PagePoint(100f, 100f), 595f, 842f)
        val pasted = checkNotNull(clip.pasteOn(to, spot, clip.bringImages(to)))
        val expected = InkPiece(pasted.strokes, pasted.pictures)
        if (erase) {
            b.eraseStrokes(expected.ids.strokes)
        } else {
            val landing = InkLanding(page, null, PageOffset(10f, 10f))
            assertTrue(to.move(expected.ids.strokes, expected.ids.pictures, landing))
        }
        assertTrue(b.removePage(inserted.id))
        assertTrue(b.undo())
        assertTrue(a.undo())
        assertTrue(a.redo())
        assertTrue(b.redo())
        assertTrue(b.pages.none { it.id == inserted.id })
        assertTrue(b.undo())
        assertTrue(b.pages.contains(inserted))
        assertEquals(expected, InkPiece(b.strokes, b.pictures))
        assertTrue(InkPiece(a.strokes, a.pictures).isEmpty)
        assertTrue(a.undo())
        assertEquals(original, InkPiece(a.strokes, a.pictures))
        assertTrue(InkPiece(b.strokes, b.pictures).isEmpty)
    }
}
