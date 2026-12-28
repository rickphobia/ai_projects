package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class CarriedCutTest {
    @get:Rule val temp = TemporaryFolder()
    private val clock = FakeClock()
    private val page = PageId.ofPdfPage(0)
    private var openA = true
    private var openB = true
    private var openC = true
    private val docA by lazy { DocumentSession.open(temp.newFile("A.pdf").toPath(), 2, clock) }
    private val docB by lazy { DocumentSession.open(temp.newFile("B.pdf").toPath(), 2, clock) }
    private val docC by lazy { DocumentSession.open(temp.newFile("C.pdf").toPath(), 2, clock) }
    private val sideA by lazy { docA.side({ openA }, {}) }
    private val sideB by lazy { docB.side({ openB }, {}) }
    private val sideC by lazy { docC.side({ openC }, {}) }

    private fun stroke(
        id: String,
        time: Long,
        x: Float = 100f,
        y: Float = 100f,
        colour: PenColour = PenColour.BLUE,
    ) = Stroke(
        StrokeId(id),
        page,
        Tool.PEN,
        colour.argb,
        2f,
        time,
        listOf(StrokePoint(x, y, 0.5f, 0), StrokePoint(x + 20, y + 10, 0.8f, 8)),
    )

    private fun spot(
        x: Float = 200f,
        y: Float = 200f,
        on: PageId = page,
    ) = PasteSpot(on, PagePoint(x, y), 595f, 842f)

    private fun cutPaste(
        from: InkSide,
        to: InkSide,
        strokes: Set<StrokeId>,
        pictures: Set<PictureId> = emptySet(),
        at: PasteSpot = spot(),
    ): PastedInk {
        val clip = checkNotNull(InkClip.cut(from, strokes, pictures) { from })
        val images = clip.bringImages(to)
        return checkNotNull(clip.pasteOn(to, at, images))
    }

    private fun times(vararg docs: DocumentSession) = docs.flatMap { it.strokes }.map { it.drawnAtMs }

    @Test
    fun `A to B then within B undoes from A redoes step by step and undoes from B`() {
        docA.addStroke(stroke("a", 1L))
        val first = cutPaste(sideA, sideB, setOf(StrokeId("a"))).strokes.ids()
        val second = cutPaste(sideB, sideB, first, at = spot(300f, 300f)).strokes.ids()

        assertTrue(docA.undo())
        assertEquals(listOf(1L), times(docA, docB))
        assertTrue(docB.strokes.isEmpty())

        assertTrue(docB.redo())
        assertEquals(first, docB.strokes.ids())
        assertTrue(docA.strokes.isEmpty())
        assertTrue(docB.redo())
        assertEquals(second, docB.strokes.ids())
        assertEquals(listOf(1L), times(docA, docB))

        assertTrue(docB.undo())
        assertEquals(first, docB.strokes.ids())
        assertTrue(docB.undo())
        assertEquals(listOf(1L), times(docA, docB))
        assertEquals(setOf(StrokeId("a")), docA.strokes.ids())
    }

    @Test
    fun `A to B to C undoes from A redoes step by step and undoes from C`() {
        docA.addStroke(stroke("a", 1L))
        val onB = cutPaste(sideA, sideB, setOf(StrokeId("a"))).strokes.ids()
        val onC = cutPaste(sideB, sideC, onB).strokes.ids()

        assertTrue(docA.undo())
        assertEquals(listOf(1L), times(docA, docB, docC))
        assertEquals(setOf(StrokeId("a")), docA.strokes.ids())

        assertFalse(docC.canRedo)
        assertFalse(docC.redo())

        assertTrue(docA.redo())
        assertEquals(onB, docB.strokes.ids())
        assertTrue(docC.strokes.isEmpty())
        assertTrue(docC.canRedo)
        assertTrue(docC.redo())
        assertEquals(onC, docC.strokes.ids())
        assertEquals(listOf(1L), times(docA, docB, docC))

        assertTrue(docC.undo())
        assertEquals(onB, docB.strokes.ids())
        assertTrue(docB.undo())
        assertEquals(setOf(StrokeId("a")), docA.strokes.ids())
        assertEquals(listOf(1L), times(docA, docB, docC))
    }

    @Test
    fun `A to B then B own ink cut along with it returns B own ink to B and A ink to A`() {
        docA.addStroke(stroke("a", 1L))
        docB.addStroke(stroke("own", 2L))
        val onB = cutPaste(sideA, sideB, setOf(StrokeId("a"))).strokes.ids()
        val onC = cutPaste(sideB, sideC, onB + StrokeId("own")).strokes.ids()

        assertTrue(docA.undo())
        assertEquals(setOf(1L), docA.strokes.map { it.drawnAtMs }.toSet())
        assertEquals(setOf(2L), docB.strokes.map { it.drawnAtMs }.toSet())
        assertTrue(docC.strokes.isEmpty())

        assertTrue(docB.redo())
        assertEquals(setOf(1L, 2L), docB.strokes.map { it.drawnAtMs }.toSet())
        assertTrue(docB.redo())
        assertEquals(onC, docC.strokes.ids())
        assertEquals(setOf(1L, 2L), times(docA, docB, docC).toSet())

        assertTrue(docB.undo())
        assertEquals(setOf(1L, 2L), docB.strokes.map { it.drawnAtMs }.toSet())
        assertTrue(docB.undo())
        assertEquals(setOf(1L), docA.strokes.map { it.drawnAtMs }.toSet())
        assertEquals(setOf(2L), docB.strokes.map { it.drawnAtMs }.toSet())
    }

    @Test
    fun `A to B within B then recoloured and moved with Lasso`() {
        docA.addStroke(stroke("a", 1L))
        val onB = cutPaste(sideA, sideB, setOf(StrokeId("a"))).strokes.ids()
        val moved = cutPaste(sideB, sideB, onB, at = spot(300f, 300f)).strokes.ids()
        docB.editStrokes(moved, StrokeEdit.Recolour(PenColour.GREEN))
        val landing =
            InkLanding.of(
                PageId.ofPdfPage(1),
                PageRect(290f, 295f, 310f, 305f),
                PagePoint(100f, 100f),
                595f,
                842f,
            )
        assertTrue(sideB.move(moved, emptySet(), landing))

        assertTrue(docA.undo())
        assertEquals(listOf(1L), times(docA, docB))
        assertTrue(docB.strokes.isEmpty())

        assertTrue(docB.redo())
        assertEquals(onB, docB.strokes.ids())
        assertTrue(docB.redo())
        assertEquals(moved, docB.strokes.ids())
        assertEquals(PenColour.BLUE.argb, docB.strokes.single().colourArgb)

        assertTrue(docB.undo())
        assertTrue(docB.undo())
        assertEquals(listOf(1L), times(docA, docB))
    }

    @Test
    fun `pasted ink erased on B together with B own ink leaves one copy and brings B own ink back`() {
        docA.addStroke(stroke("a", 1L))
        val onB = cutPaste(sideA, sideB, setOf(StrokeId("a"))).strokes.ids()
        docB.addStroke(stroke("own", 2L))
        docB.eraseStrokes(onB + StrokeId("own"))

        assertTrue(docA.undo())
        assertEquals(listOf(1L), times(docA, docB))
        assertTrue(docB.strokes.isEmpty())

        assertTrue(docB.undo())
        assertEquals(setOf(1L), docA.strokes.map { it.drawnAtMs }.toSet())
        assertEquals(setOf(2L), docB.strokes.map { it.drawnAtMs }.toSet())
    }

    @Test
    fun `pasted ink moved to an Inserted page of B and that page removed leaves one copy`() {
        docA.addStroke(stroke("a", 1L))
        val onB = cutPaste(sideA, sideB, setOf(StrokeId("a"))).strokes.ids()
        val inserted = checkNotNull(docB.insertPageAfter(page, PageBackground.BLANK)).id
        val landing = InkLanding.of(inserted, PageRect(190f, 195f, 210f, 205f), PagePoint(200f, 200f), 595f, 842f)
        assertTrue(sideB.move(onB, emptySet(), landing))
        assertTrue(docB.removePage(inserted))

        assertTrue(docA.undo())
        assertEquals(listOf(1L), times(docA, docB))
        assertTrue(docB.strokes.isEmpty())

        assertTrue(docB.undo())
        assertTrue(docB.pages.any { it.id == inserted })
        assertTrue(docB.strokes.isEmpty())
        assertEquals(listOf(1L), times(docA, docB))
    }

    @Test
    fun `C closed makes Undo on A change nothing on any side`() {
        docA.addStroke(stroke("a", 1L))
        val onB = cutPaste(sideA, sideB, setOf(StrokeId("a"))).strokes.ids()
        val onC = cutPaste(sideB, sideC, onB).strokes.ids()
        openC = false

        assertFalse(docA.undo())
        assertTrue(docA.strokes.isEmpty())
        assertTrue(docB.strokes.isEmpty())
        assertEquals(onC, docC.strokes.ids())
        assertEquals(listOf(1L), times(docA, docB, docC))
    }

    @Test
    fun `ink moved on A cut to B undone twice leaves Redo on B grey until A move is made again`() {
        docA.addStroke(stroke("a", 1L))
        docA.editStrokes(setOf(StrokeId("a")), StrokeEdit.Move(PageOffset(20f, 20f)))
        cutPaste(sideA, sideB, setOf(StrokeId("a")))

        assertTrue(docA.undo())
        assertTrue(docA.undo())
        assertFalse(docB.canRedo)
        assertFalse(docB.redo())

        assertTrue(docA.redo())
        assertTrue(docB.canRedo)
        assertTrue(docB.redo())
        assertEquals(listOf(1L), times(docA, docB))
        assertTrue(docA.strokes.isEmpty())
    }

    @Test
    fun `a Picture carried A to B to B between two Documents undoes and redoes cleanly`() {
        val image = temp.newFile("pic.png").toPath().also { Files.write(it, byteArrayOf(1, 2, 3)) }
        val pic = docA.placePicture(image, "png", page, PictureFrame(10f, 10f, 40f, 40f))
        val onB = cutPaste(sideA, sideB, emptySet(), setOf(pic.id)).pictures.single().id
        val moved = cutPaste(sideB, sideB, emptySet(), setOf(onB), spot(350f, 350f)).pictures.single().id

        assertTrue(docA.undo())
        assertEquals(listOf(pic.id), docA.pictures.map { it.id })
        assertTrue(docB.pictures.isEmpty())

        assertTrue(docB.redo())
        assertEquals(listOf(onB), docB.pictures.map { it.id })
        assertTrue(docB.redo())
        assertEquals(listOf(moved), docB.pictures.map { it.id })
        assertTrue(docA.pictures.isEmpty())

        assertTrue(docB.undo())
        assertEquals(listOf(onB), docB.pictures.map { it.id })
        assertTrue(docB.undo())
        assertEquals(listOf(pic.id), docA.pictures.map { it.id })
    }
}
