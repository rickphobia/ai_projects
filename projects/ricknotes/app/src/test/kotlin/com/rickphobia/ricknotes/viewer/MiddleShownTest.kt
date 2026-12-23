package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import org.junit.Assert.assertEquals
import org.junit.Test

/** Where Paste in the page menu puts a picture. */
class MiddleShownTest {
    private val screen = ViewportSize(1000, 800)

    private fun page(
        left: Float,
        top: Float,
        scale: Float,
    ) = PagePlacement(PageId.ofPdfPage(0), left, top, scale, widthPt = 600f, heightPt = 800f)

    @Test
    fun `a page wholly on screen takes it in its middle`() {
        assertEquals(ScreenPoint(500f, 220f), middleShown(page(350f, 20f, 0.5f), screen))
    }

    @Test
    fun `a zoomed page takes it in the middle of the screen, not of the page`() {
        assertEquals(ScreenPoint(500f, 400f), middleShown(page(-500f, -900f, 3f), screen))
    }

    @Test
    fun `a page half scrolled away takes it in the part that shows`() {
        assertEquals(ScreenPoint(500f, 100f), middleShown(page(200f, -600f, 1f), screen))
        assertEquals(ScreenPoint(500f, 700f), middleShown(page(200f, 600f, 1f), screen))
    }
}
