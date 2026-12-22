package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.redink.MarkedPage
import com.rickphobia.ricknotes.core.redink.RedMarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

private const val PAGE_WIDTH = 595f
private const val PAGE_HEIGHT = 842f

class StrokeEditTest {
    @get:Rule val folder = TemporaryFolder()

    private val pdf by lazy { folder.newFile("Week 1.pdf").toPath() }
    private val inkFile get() = pdf.resolveSibling("Week 1.pdf.ink.json")
    private val page = PageId.ofPdfPage(0)

    private fun open() = DocumentSession.open(pdf, 1, FakeClock())

    private fun stroke(
        id: String,
        tool: InkTool,
        vararg xy: Pair<Float, Float>,
    ) = Stroke(
        StrokeId(id),
        page,
        tool.tool,
        tool.colourArgb,
        tool.widthPt,
        drawnAtMs = 1_000,
        points = xy.mapIndexed { i, (x, y) -> StrokePoint(x, y, 0.5f, i * 8L) },
    )

    private val black = stroke("black", InkTool.Pen(PenColour.BLACK), 100f to 200f, 160f to 240f)
    private val yellow = stroke("yellow", InkTool.Highlighter, 110f to 210f, 150f to 210f)
    private val red = stroke("red", InkTool.Pen(PenColour.RED), 120f to 220f, 140f to 230f)
    private val left = stroke("left alone", InkTool.Pen(PenColour.BLUE), 300f to 300f)
    private val drawn = listOf(black, yellow, left, red)
    private val selected = setOf(black.id, yellow.id, red.id)

    private fun DocumentSession.redMarks(): List<StrokeId> =
        RedMarks
            .find(strokes, listOf(MarkedPage(page, PAGE_WIDTH, PAGE_HEIGHT)), nowMs = 1_000_000, hiddenStrokes)
            .flatMap { it.strokeIds }

    private fun recolour(colour: PenColour) = StrokeEdit.Recolour(colour)

    // Makes [edit] on three of four strokes, then checks undo, redo and the saved file against [edited].
    private fun checkOneStep(
        edit: StrokeEdit,
        edited: List<Stroke>,
    ) {
        val session = open()
        drawn.forEach(session::addStroke)

        assertTrue(session.editStrokes(selected, edit))
        assertEquals(edited, session.strokes)

        session.undo()
        assertEquals(drawn, session.strokes)
        session.redo()
        assertEquals(edited, session.strokes)

        session.saveNow()
        assertEquals(edited, open().strokes)
    }

    @Test
    fun `recolouring three strokes is one step, keeps the highlighter see-through and is saved`() {
        val grey = PenColour.GREY.argb
        val seeThroughGrey = 0x66757575
        checkOneStep(
            recolour(PenColour.GREY),
            listOf(
                black.copy(colourArgb = grey),
                yellow.copy(colourArgb = seeThroughGrey),
                left,
                red.copy(colourArgb = grey),
            ),
        )
    }

    @Test
    fun `resizing three strokes scales points and width from the corner, is one step and is saved`() {
        fun Stroke.twice(vararg xy: Pair<Float, Float>) =
            copy(widthPt = widthPt * 2, points = points.zip(xy) { point, (x, y) -> point.copy(x = x, y = y) })
        checkOneStep(
            StrokeEdit.Resize(PagePoint(100f, 200f), 2f),
            listOf(
                black.twice(100f to 200f, 220f to 280f),
                yellow.twice(120f to 220f, 200f to 220f),
                left,
                red.twice(140f to 240f, 180f to 260f),
            ),
        )
    }

    @Test
    fun `an edit that changes nothing is not a step`() {
        val session = open()
        session.addStroke(black)

        assertFalse(session.editStrokes(setOf(black.id), recolour(PenColour.BLACK)))
        assertFalse(session.editStrokes(setOf(black.id), StrokeEdit.Resize(PagePoint(100f, 200f), 1f)))
        session.undo()

        assertEquals(emptyList<Stroke>(), session.strokes)
    }

    @Test
    fun `a stroke recoloured away from red leaves the Red marks, and undo brings it back`() {
        val session = open()
        drawn.forEach(session::addStroke)
        assertEquals(listOf(red.id), session.redMarks())

        session.editStrokes(setOf(red.id), recolour(PenColour.BLUE))
        assertEquals(emptyList<StrokeId>(), session.redMarks())
        session.undo()
        assertEquals(listOf(red.id), session.redMarks())
    }

    @Test
    fun `strokes made red never become a Red mark, also after redo and reopening, and real red ink stays one`() {
        val session = open()
        drawn.forEach(session::addStroke)

        session.editStrokes(selected, recolour(PenColour.RED))
        assertEquals(listOf(red.id), session.redMarks())
        session.undo()
        assertEquals("nothing stays hidden after undo", emptySet<StrokeId>(), session.hiddenStrokes)
        session.redo()
        session.saveNow()

        assertEquals(listOf(red.id), open().redMarks())
    }

    @Test
    fun `undoing a recolour keeps a Not a mistake tapped after it`() {
        val session = open()
        drawn.forEach(session::addStroke)
        session.editStrokes(setOf(black.id), recolour(PenColour.RED))
        session.hideNotMistakes(setOf(red.id))

        session.undo()

        assertEquals(setOf(red.id), session.hiddenStrokes)
    }

    @Test
    fun `an Ink file from before grey opens as it was and isn't written until edited`() {
        val old =
            """{"formatVersion":3,"pdfPageCount":1,"pages":[{"id":"pdf-1"}],"strokes":[{"id":"a","page":"pdf-1",""" +
                """"tool":"pen","colour":"#FFD32F2F","widthPt":1.5,"drawnAtMs":1000,"points":"1000,2000,500,0"}]}"""
        Files.writeString(inkFile, old)

        val session = open()
        session.saveNow()
        assertEquals(old, Files.readString(inkFile))
        assertEquals(listOf(StrokeId("a")), session.redMarks())

        session.editStrokes(setOf(StrokeId("a")), recolour(PenColour.GREY))
        session.saveNow()
        // The format version and colour form an app from before grey reads.
        val now = Files.readString(inkFile)
        assertTrue(now, "\"formatVersion\": 3" in now && "\"colour\": \"#FF757575\"" in now)
    }

    @Test
    fun `dragging the corner out along the box resizes it by as much, from the opposite corner`() {
        val resize = StrokeResize(listOf(black), PAGE_WIDTH, PAGE_HEIGHT)
        val box = checkNotNull(boundsOf(listOf(black)))
        val half = PageOffset((box.right - box.left) / 2, (box.bottom - box.top) / 2)

        val bigger = resize.draggedBy(half)

        assertEquals(PagePoint(box.left, box.top), bigger.corner)
        assertEquals(1.5f, bigger.scale, 0.001f)
        val resized = checkNotNull(boundsOf(listOf(bigger.applyTo(black))))
        assertEquals(box.right + half.dx, resized.right, 0.01f)
        assertEquals("the box shown while dragging is the one saved", bigger.applyTo(box).bottom, resized.bottom, 0.01f)
    }

    @Test
    fun `the height of a flat underline doesn't make it jump`() {
        val underline = stroke("u", InkTool.Pen(PenColour.BLACK), 100f to 200f, 200f to 200f)

        val scale = StrokeResize(listOf(underline), PAGE_WIDTH, PAGE_HEIGHT).draggedBy(PageOffset(0f, 10f)).scale

        assertEquals(1f, scale, 0.01f)
    }

    @Test
    fun `a resize stops at the page's edges and at the smallest and largest sizes`() {
        val far = PageOffset(9_000f, 9_000f)
        val back = PageOffset(-9_000f, -9_000f)

        val biggest =
            checkNotNull(boundsOf(listOf(StrokeResize(listOf(black), 200f, 900f).draggedBy(far).applyTo(black))))
        assertEquals(200f, biggest.right, 0.01f)
        assertEquals(
            48f,
            StrokeResize(listOf(left), PAGE_WIDTH, PAGE_HEIGHT).draggedBy(far).applyTo(left).widthPt,
            0.01f,
        )
        val smallest =
            checkNotNull(boundsOf(listOf(StrokeResize(listOf(black), 595f, 842f).draggedBy(back).applyTo(black))))
        assertTrue("$smallest", smallest.right - smallest.left >= 10f)
        assertEquals(0.3f, StrokeResize(listOf(black), 595f, 842f).draggedBy(back).applyTo(black).widthPt, 0.01f)
    }

    @Test
    fun `a highlighter along the page's top or left edge doesn't shrink off the page`() {
        val top = stroke("top", InkTool.Highlighter, 100f to 2f, 300f to 2f)
        val left = stroke("left", InkTool.Highlighter, 2f to 100f, 2f to 300f)

        val smallTop = StrokeResize(listOf(top), PAGE_WIDTH, PAGE_HEIGHT).draggedBy(PageOffset(-159f, -9f)).applyTo(top)
        val smallLeft =
            StrokeResize(
                listOf(left),
                PAGE_WIDTH,
                PAGE_HEIGHT,
            ).draggedBy(PageOffset(-9f, -159f)).applyTo(left)

        assertTrue("$smallTop", smallTop.widthPt < 6f && smallTop.points.all { it.y >= 0f })
        assertTrue("$smallLeft", smallLeft.widthPt < 6f && smallLeft.points.all { it.x >= 0f })
    }

    @Test
    fun `ink already past a limit keeps its size but doesn't go further`() {
        // A dot is under the smallest box, and this page ends inside the black stroke.
        assertEquals(1f, StrokeResize(listOf(left), 595f, 842f).draggedBy(PageOffset(-50f, -50f)).scale, 0f)
        assertEquals(1f, StrokeResize(listOf(black), 150f, 842f).draggedBy(PageOffset(50f, 50f)).scale, 0f)
    }
}
