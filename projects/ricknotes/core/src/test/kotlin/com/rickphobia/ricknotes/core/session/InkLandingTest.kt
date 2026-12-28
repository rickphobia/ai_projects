package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InkLandingTest {
    private val target = PageId.ofPdfPage(1)

    @Test
    fun `a box that fits keeps its size and centres at the wanted point`() {
        val box = PageRect(10f, 20f, 50f, 60f)

        val landing = InkLanding.of(target, box, PagePoint(200f, 300f), widthPt = 595f, heightPt = 842f)

        assertNull(landing.resize)
        assertEquals(PageRect(180f, 280f, 220f, 320f), landing.applyTo(box))
        assertEquals(target, landing.pageId)
    }

    @Test
    fun `a box near each edge is clamped wholly onto the page`() {
        val box = PageRect(0f, 0f, 100f, 60f)

        val topLeft = InkLanding.of(target, box, PagePoint(10f, 5f), widthPt = 400f, heightPt = 300f)
        assertEquals(PageRect(0f, 0f, 100f, 60f), topLeft.applyTo(box))

        val bottomRight = InkLanding.of(target, box, PagePoint(395f, 295f), widthPt = 400f, heightPt = 300f)
        assertEquals(PageRect(300f, 240f, 400f, 300f), bottomRight.applyTo(box))
    }

    @Test
    fun `ink too wide or too tall for a smaller page shrinks to fit and stays on it`() {
        val wide = PageRect(100f, 100f, 700f, 200f)
        val landedWide = InkLanding.of(target, wide, PagePoint(150f, 200f), widthPt = 300f, heightPt = 400f)
        assertEquals(0.5f, checkNotNull(landedWide.resize).scale, TOLERANCE)
        assertRectEquals(PageRect(0f, 175f, 300f, 225f), landedWide.applyTo(wide))

        val tall = PageRect(0f, 0f, 100f, 800f)
        val landedTall = InkLanding.of(target, tall, PagePoint(200f, 200f), widthPt = 300f, heightPt = 400f)
        assertEquals(0.5f, checkNotNull(landedTall.resize).scale, TOLERANCE)
        assertRectEquals(PageRect(175f, 0f, 225f, 400f), landedTall.applyTo(tall))
    }

    @Test
    fun `a different page size shrinks only when needed, and a null height grows downwards`() {
        val box = PageRect(0f, 0f, 200f, 600f)

        val onQuestion = InkLanding.of(target, box, PagePoint(100f, 900f), widthPt = 400f, heightPt = null)
        assertNull(onQuestion.resize)
        assertRectEquals(PageRect(0f, 600f, 200f, 1200f), onQuestion.applyTo(box))

        val onShort = InkLanding.of(target, box, PagePoint(100f, 100f), widthPt = 400f, heightPt = 300f)
        assertEquals(0.5f, checkNotNull(onShort.resize).scale, TOLERANCE)
        assertRectEquals(PageRect(50f, 0f, 150f, 300f), onShort.applyTo(box))
    }

    @Test
    fun `applying a landing to a stroke and Picture keeps their IDs, time and image file`() {
        val stroke =
            Stroke(
                StrokeId("s1"),
                PageId.ofPdfPage(0),
                Tool.PEN,
                PenColour.BLUE.argb,
                widthPt = 4f,
                drawnAtMs = 1234L,
                points = listOf(StrokePoint(10f, 20f, 0.5f, 0), StrokePoint(110f, 70f, 0.8f, 15)),
            )
        val picture = Picture(PictureId("p1"), PageId.ofPdfPage(0), "p1.png", 10f, 20f, 100f, 50f)
        val box = PageRect(10f, 20f, 110f, 70f)

        val landing = InkLanding.of(target, box, PagePoint(25f, 100f), widthPt = 50f, heightPt = 200f)
        val movedStroke = landing.applyTo(stroke)
        val movedPicture = landing.applyTo(picture)

        assertEquals(stroke.id, movedStroke.id)
        assertEquals(stroke.drawnAtMs, movedStroke.drawnAtMs)
        assertEquals(target, movedStroke.pageId)
        assertEquals(2f, movedStroke.widthPt, TOLERANCE)
        assertEquals(0f, movedStroke.points.first().x, TOLERANCE)
        assertEquals(50f, movedStroke.points.last().x, TOLERANCE)

        assertEquals(picture.id, movedPicture.id)
        assertEquals(picture.imageFile, movedPicture.imageFile)
        assertEquals(target, movedPicture.pageId)
        assertEquals(50f, movedPicture.widthPt, TOLERANCE)
        assertEquals(25f, movedPicture.heightPt, TOLERANCE)
    }

    @Test
    fun `fitScale shrinks only when too big and scales the grab offset so the grabbed spot stays under the pen`() {
        val wide = PageRect(0f, 0f, 600f, 200f)
        val scale = InkLanding.fitScale(wide, widthPt = 300f, heightPt = 400f)
        assertEquals(0.5f, scale, TOLERANCE)
        assertEquals(1f, InkLanding.fitScale(wide, widthPt = 600f, heightPt = 200f), TOLERANCE)
        assertEquals(1f, InkLanding.fitScale(wide, widthPt = 600f, heightPt = null), TOLERANCE)

        // Grabbed at (300, 180): 80 pt below centre (300, 100), i.e. 90% down the box.
        val grabOffset = PageOffset(0f, 80f)
        val pen = PagePoint(150f, 200f)
        val middle = PagePoint(pen.x - grabOffset.dx * scale, pen.y - grabOffset.dy * scale)
        val landing = InkLanding.of(target, wide, middle, widthPt = 300f, heightPt = 400f)
        val landed = landing.applyTo(wide)
        val grabbedSpotY = landed.top + (landed.bottom - landed.top) * 0.9f
        assertEquals(pen.y, grabbedSpotY, TOLERANCE)
    }

    private fun assertRectEquals(
        expected: PageRect,
        actual: PageRect,
    ) {
        assertEquals(expected.left, actual.left, TOLERANCE)
        assertEquals(expected.top, actual.top, TOLERANCE)
        assertEquals(expected.right, actual.right, TOLERANCE)
        assertEquals(expected.bottom, actual.bottom, TOLERANCE)
    }

    private companion object {
        const val TOLERANCE = 0.01f
    }
}
