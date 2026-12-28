package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.InkLanding
import com.rickphobia.ricknotes.core.session.PageOffset
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.StrokeEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LassoCornerTest {
    private val density = 2f
    private val page = PagePlacement(PageId.ofPdfPage(0), 0f, 0f, 1f, widthPt = 595f, heightPt = 842f)

    // A 2560 px tablet page over 595 pt is 1x (~4.3 px/pt): 0.5x, 1x, 3x, a split (half of 1x),
    // and a split at 0.5x (~1.08 px/pt).
    private val fullScale = 2560f / 595f
    private val scales =
        listOf(
            0.5f * fullScale,
            fullScale,
            3f * fullScale,
            fullScale / 2f,
            0.5f * fullScale / 2f,
        )

    private fun pageAtScale(scale: Float) = page.copy(pixelsPerPoint = scale)

    private fun selected(
        bounds: PageRect,
        ids: Set<StrokeId> = setOf(StrokeId("a")),
        picture: PictureId? = null,
    ) = LassoSelection(page.pageId, ids, bounds, bounds, picture = picture)

    private fun assertContainsSquare(
        selection: LassoSelection,
        at: PagePlacement,
    ) {
        val square = selection.cornerSquare(at.widthPt, at.heightPt, at.pixelsPerPoint, density)
        val corners =
            listOf(
                PagePoint(square.left, square.top),
                PagePoint(square.right, square.top),
                PagePoint(square.left, square.bottom),
                PagePoint(square.right, square.bottom),
            )
        for (corner in corners) {
            assertTrue(
                "square corner $corner missing at scale ${at.pixelsPerPoint}",
                selection.cornerAt(at, corner, density),
            )
        }
    }

    @Test
    fun `a pen down on the corner of selected strokes resizes and elsewhere in the box doesn't`() {
        val selection = selected(PageRect(100f, 100f, 300f, 200f))

        assertTrue(selection.cornerAt(page, PagePoint(306f, 206f), density = 1f))
        assertTrue(selection.cornerAt(page, PagePoint(295f, 195f), density = 1f))
        assertFalse(selection.cornerAt(page, PagePoint(280f, 150f), density = 1f))
        assertFalse(selection.cornerAt(page.copy(pageId = PageId.ofPdfPage(1)), PagePoint(306f, 206f), density = 1f))
    }

    @Test
    fun `most of a small box still moves it`() {
        val selection = selected(PageRect(100f, 100f, 110f, 110f))

        assertTrue(selection.cornerAt(page, PagePoint(114f, 114f), density = 1f))
        assertFalse(selection.cornerAt(page, PagePoint(105f, 105f), density = 1f))
        assertFalse(selection.cornerAt(page, PagePoint(114f, 98f), density = 1f))
    }

    @Test
    fun `touch area contains the drawn square and grabs 20 dp out at every scale and in a split`() {
        val selection = selected(PageRect(100f, 100f, 300f, 200f))
        for (at in scales.map(::pageAtScale)) {
            assertContainsSquare(selection, at)
            val corner = selection.corner(at.widthPt, at.heightPt)
            val twentyDpPt = 20f * density / at.pixelsPerPoint
            val twentyFiveDpPt = 25f * density / at.pixelsPerPoint
            assertTrue(
                "20 dp out at ${at.pixelsPerPoint}",
                selection.cornerAt(at, PagePoint(corner.x + twentyDpPt, corner.y + twentyDpPt), density),
            )
            assertFalse(
                "25 dp out at ${at.pixelsPerPoint}",
                selection.cornerAt(at, PagePoint(corner.x + twentyFiveDpPt, corner.y), density),
            )
            assertFalse(
                "other page at ${at.pixelsPerPoint}",
                selection.cornerAt(at.copy(pageId = PageId.ofPdfPage(1)), corner, density),
            )
        }
    }

    @Test
    fun `a tiny selection moves by its middle and resizes by the drawn square's middle at every scale`() {
        val dot = selected(PageRect(100f, 100f, 102f, 102f))
        val middle = PagePoint(101f, 101f)
        for (scale in scales) {
            val at = pageAtScale(scale)
            assertContainsSquare(dot, at)
            assertTrue("middle moves at $scale", dot.grabbedAt(at, middle, density))
            assertFalse("middle does not resize at $scale", dot.cornerAt(at, middle, density))
            val square = dot.cornerSquare(at.widthPt, at.heightPt, at.pixelsPerPoint, density)
            val squareMiddle = PagePoint((square.left + square.right) / 2, (square.top + square.bottom) / 2)
            assertTrue("square middle resizes at $scale", dot.cornerAt(at, squareMiddle, density))
        }
    }

    @Test
    fun `a tiny Picture uses the same rule so its middle moves and its square resizes`() {
        val tinyPicture = selected(PageRect(100f, 100f, 104f, 104f), ids = emptySet(), picture = PictureId("p1"))
        val middle = PagePoint(102f, 102f)
        for (scale in scales) {
            val at = pageAtScale(scale)
            assertContainsSquare(tinyPicture, at)
            assertTrue("tiny Picture middle moves at $scale", tinyPicture.grabbedAt(at, middle, density))
            assertFalse("tiny Picture middle does not resize at $scale", tinyPicture.cornerAt(at, middle, density))
            val square = tinyPicture.cornerSquare(at.widthPt, at.heightPt, at.pixelsPerPoint, density)
            val squareMiddle = PagePoint((square.left + square.right) / 2, (square.top + square.bottom) / 2)
            assertTrue("tiny Picture square middle resizes at $scale", tinyPicture.cornerAt(at, squareMiddle, density))
        }
    }

    @Test
    fun `the drawn square is 12 dp a side and shifts outward on a tiny box`() {
        val at = pageAtScale(1f)
        val dot = selected(PageRect(100f, 100f, 102f, 102f))
        val square = dot.cornerSquare(at.widthPt, at.heightPt, at.pixelsPerPoint, density)
        val corner = dot.corner(at.widthPt, at.heightPt)
        assertEquals(24f, square.right - square.left, 0.001f)
        assertEquals(24f, square.bottom - square.top, 0.001f)
        // Box with 6 pt margin is 94..108 (width 14), so 30% is 4.2 pt inward instead of 12 pt.
        assertEquals(corner.x - 4.2f, square.left, 0.001f)
        assertEquals(corner.y - 4.2f, square.top, 0.001f)
    }

    @Test
    fun `the corner of strokes by the page's edge is on the page, where the pen can reach it`() {
        val selection = selected(PageRect(500f, 800f, 594f, 841f))

        assertEquals(PagePoint(595f, 842f), selection.corner(page.widthPt, page.heightPt))
        assertTrue(selection.cornerAt(page, PagePoint(585f, 832f), density))
        assertContainsSquare(selection, page)
    }

    @Test
    fun `a move after a resize that changed nothing is saved as that move`() {
        // A dot is at the smallest size already, so dragging its corner in leaves it at 1x.
        val resized = selected(PageRect(99f, 99f, 101f, 101f)).copy(resize = StrokeEdit.Resize(PagePoint(99f, 99f), 1f))
        assertNull(resized.strokeEdit)

        val moved = resized.settled().copy(drag = PageOffset(20f, 0f))

        assertEquals(StrokeEdit.Move(PageOffset(20f, 0f)), moved.strokeEdit)
        assertEquals(PageRect(119f, 99f, 121f, 101f), moved.settled().bounds)
    }

    @Test
    fun `a loop round no strokes has no corner to drag`() {
        val empty = selected(PageRect(100f, 100f, 300f, 200f), ids = emptySet())
        assertFalse(empty.cornerAt(page, PagePoint(306f, 206f), density))
    }

    @Test
    fun `hitByTap tells inside, corner, outside, another page, and a selection with no strokes`() {
        val strokes = selected(PageRect(100f, 100f, 300f, 200f))
        val corner = strokes.corner(page.widthPt, page.heightPt)
        assertTrue(strokes.hitByTap(page, PagePoint(200f, 150f), density))
        assertTrue(strokes.hitByTap(page, PagePoint(corner.x + 20f * density, corner.y + 20f * density), density))
        assertFalse(strokes.hitByTap(page, PagePoint(500f, 500f), density))
        assertFalse(strokes.hitByTap(page.copy(pageId = PageId.ofPdfPage(1)), PagePoint(200f, 150f), density))

        val printedText = selected(PageRect(100f, 100f, 300f, 200f), ids = emptySet())
        assertTrue(printedText.hitByTap(page, PagePoint(200f, 150f), density))
        assertFalse(printedText.hitByTap(page, PagePoint(500f, 500f), density))
        assertFalse(printedText.hitByTap(page.copy(pageId = PageId.ofPdfPage(1)), PagePoint(200f, 150f), density))
    }

    @Test
    fun `grabbedAt, cornerAt and hitByTap follow shownOn while landing on another page`() {
        val other = PageId.ofPdfPage(1)
        val landing = InkLanding(other, resize = null, offset = PageOffset(50f, 40f))
        val selection = selected(PageRect(100f, 100f, 200f, 160f)).copy(landing = landing)
        val otherPage = page.copy(pageId = other)

        assertFalse(selection.grabbedAt(page, PagePoint(150f, 130f), density))
        assertFalse(selection.hitByTap(page, PagePoint(150f, 130f), density))
        assertTrue(selection.grabbedAt(otherPage, PagePoint(200f, 170f), density))
        assertTrue(selection.hitByTap(otherPage, PagePoint(200f, 170f), density))
        assertTrue(selection.cornerAt(otherPage, PagePoint(256f, 206f), density))
    }
}
