package com.rickphobia.ricknotes.core.ink

import org.junit.Assert.assertEquals
import org.junit.Test

class PictureFrameTest {
    private val wideShot = PictureSize(2000f, 1000f)

    @Test
    fun `a wide screenshot fits half the page's width, keeps its shape and is centred where it was dropped`() {
        val frame = fitPicture(wideShot, PagePoint(300f, 400f), pageWidthPt = 600f, pageHeightPt = 800f)

        assertEquals(PictureFrame(left = 150f, top = 325f, widthPt = 300f, heightPt = 150f), frame)
    }

    @Test
    fun `a tall image fits half the page's height`() {
        val frame = fitPicture(PictureSize(500f, 4000f), PagePoint(300f, 400f), pageWidthPt = 600f, pageHeightPt = 800f)

        assertEquals(400f, frame.heightPt)
        assertEquals(50f, frame.widthPt)
    }

    @Test
    fun `a small image is not blown up past one pixel per point`() {
        val frame = fitPicture(PictureSize(100f, 50f), PagePoint(300f, 400f), pageWidthPt = 600f, pageHeightPt = 800f)

        assertEquals(100f, frame.widthPt)
        assertEquals(50f, frame.heightPt)
    }

    @Test
    fun `an image dropped near an edge is moved in so it is wholly on the page`() {
        val corner = fitPicture(wideShot, PagePoint(590f, 795f), pageWidthPt = 600f, pageHeightPt = 800f)
        val otherCorner = fitPicture(wideShot, PagePoint(-20f, 0f), pageWidthPt = 600f, pageHeightPt = 800f)

        assertEquals(PictureFrame(left = 300f, top = 650f, widthPt = 300f, heightPt = 150f), corner)
        assertEquals(PictureFrame(left = 0f, top = 0f, widthPt = 300f, heightPt = 150f), otherCorner)
    }

    private val placed = PictureFrame(left = 100f, top = 200f, widthPt = 200f, heightPt = 100f)

    @Test
    fun `dragging the corner resizes from the top-left corner and keeps the shape`() {
        val bigger = resizedPicture(placed, corner = PagePoint(500f, 320f), pageWidthPt = 600f, pageHeightPt = 800f)

        assertEquals(PictureFrame(left = 100f, top = 200f, widthPt = 400f, heightPt = 200f), bigger)
    }

    @Test
    fun `a resized Picture stays on its page`() {
        val pastRight = resizedPicture(placed, corner = PagePoint(900f, 300f), pageWidthPt = 600f, pageHeightPt = 800f)
        val pastBottom =
            resizedPicture(placed, corner = PagePoint(200f, 1200f), pageWidthPt = 600f, pageHeightPt = 450f)

        assertEquals(PictureFrame(left = 100f, top = 200f, widthPt = 500f, heightPt = 250f), pastRight)
        assertEquals(PictureFrame(left = 100f, top = 200f, widthPt = 500f, heightPt = 250f), pastBottom)
    }

    @Test
    fun `a Picture can't be shrunk out of reach`() {
        val tiny = resizedPicture(placed, corner = PagePoint(90f, 190f), pageWidthPt = 600f, pageHeightPt = 800f)

        assertEquals(PictureFrame(left = 100f, top = 200f, widthPt = 40f, heightPt = 20f), tiny)
    }

    @Test
    fun `a copied area is pasted at the size it was, or half the page if it was bigger`() {
        val page = PagePoint(300f, 400f)
        val small = fitPicture(PictureSize(100f, 50f), page, pageWidthPt = 600f, pageHeightPt = 800f)
        val big = fitPicture(PictureSize(500f, 250f), page, pageWidthPt = 600f, pageHeightPt = 800f)

        assertEquals(PictureFrame(250f, 375f, 100f, 50f), small)
        assertEquals(PictureFrame(150f, 325f, 300f, 150f), big)
    }

    @Test
    fun `a copied area goes at the top of a new page at its own size, in the middle`() {
        val frame = topOfPage(200f, 100f, pageWidthPt = 600f, pageHeightPt = 800f)

        assertEquals(PictureFrame(200f, 28f, 200f, 100f), frame)
    }

    @Test
    fun `a copied area too big for a new page shrinks to fit, keeping its shape and leaving room below`() {
        val wide = topOfPage(1088f, 200f, pageWidthPt = 600f, pageHeightPt = 800f)
        val tall = topOfPage(500f, 960f, pageWidthPt = 600f, pageHeightPt = 800f)

        assertEquals(PictureFrame(28f, 28f, 544f, 100f), wide)
        assertEquals(175f, tall.left, 0.01f)
        assertEquals(250f, tall.widthPt, 0.01f)
        assertEquals(480f, tall.heightPt, 0.01f)
    }
}
