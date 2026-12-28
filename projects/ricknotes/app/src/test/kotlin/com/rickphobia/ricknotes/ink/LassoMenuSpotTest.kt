package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.PageRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LassoMenuSpotTest {
    private val screen = ScreenSize(1000f, 800f)
    private val menu = ScreenSize(200f, 50f)

    @Test
    fun `the menu sits just below the selection, lined up with its left edge`() {
        val box = ScreenBox(100f, 100f, 300f, 200f)

        assertEquals(MenuSpot(100f, 210f), lassoMenuSpot(box, menu, screen, gap = 10f))
    }

    @Test
    fun `near the bottom of the screen it goes above the selection`() {
        val box = ScreenBox(100f, 600f, 300f, 780f)

        assertEquals(MenuSpot(100f, 540f), lassoMenuSpot(box, menu, screen, gap = 10f))
    }

    @Test
    fun `a selection filling the screen's height keeps the menu inside the screen`() {
        val box = ScreenBox(100f, -50f, 300f, 900f)

        assertEquals(MenuSpot(100f, 0f), lassoMenuSpot(box, menu, screen, gap = 10f))
    }

    @Test
    fun `with no room above or below a tall selection, the menu leaves its bottom-right corner free`() {
        val box = ScreenBox(100f, 70f, 220f, 576f)

        val spot = lassoMenuSpot(box, ScreenSize(240f, 96f), ScreenSize(600f, 600f), gap = 12f)

        assertEquals(MenuSpot(100f, 70f), spot)
    }

    @Test
    fun `near the right edge the menu is pulled back onto the screen`() {
        val box = ScreenBox(900f, 100f, 1100f, 200f)

        assertEquals(MenuSpot(800f, 210f), lassoMenuSpot(box, menu, screen, gap = 10f))
    }

    @Test
    fun `a selection past the left edge keeps the menu at the left edge`() {
        val box = ScreenBox(-150f, 100f, 50f, 200f)

        assertEquals(MenuSpot(0f, 210f), lassoMenuSpot(box, menu, screen, gap = 10f))
    }

    private fun screenRect(
        page: PagePlacement,
        rect: PageRect,
    ): ScreenBox {
        val topLeft = page.toScreen(PagePoint(rect.left, rect.top))
        val bottomRight = page.toScreen(PagePoint(rect.right, rect.bottom))
        return ScreenBox(topLeft.x, topLeft.y, bottomRight.x, bottomRight.y)
    }

    private fun overlaps(
        a: ScreenBox,
        b: ScreenBox,
    ): Boolean = a.left < b.right && a.right > b.left && a.top < b.bottom && a.bottom > b.top

    @Test
    fun `the menu stays clear of the corner touch area at every scale and in a split`() {
        val density = 2f
        val gap = LASSO_MENU_GAP.value * density
        val fullScale = 2560f / 595f
        val scales = listOf(0.5f * fullScale, fullScale, 3f * fullScale, fullScale / 2f)
        val boxes = listOf(PageRect(100f, 100f, 300f, 200f), PageRect(100f, 100f, 102f, 102f))
        for (scale in scales) {
            val page = PagePlacement(PageId.ofPdfPage(0), 0f, 0f, scale, widthPt = 595f, heightPt = 842f)
            for (bounds in boxes) {
                val selection = LassoSelection(page.pageId, setOf(StrokeId("a")), bounds, bounds)
                val box = screenRect(page, selection.box)
                val touch = screenRect(page, selection.cornerTouchArea(page, density))
                val wideMenu = ScreenSize(maxOf(menu.width, box.right - box.left), menu.height)
                val tallScreen = ScreenSize(box.right + wideMenu.width, box.bottom + gap + wideMenu.height + 100f)
                val spot = lassoMenuSpot(box, wideMenu, tallScreen, gap)
                val placed = ScreenBox(spot.x, spot.y, spot.x + wideMenu.width, spot.y + wideMenu.height)
                assertTrue("menu should sit below at $scale for $bounds", spot.y > box.bottom)
                assertFalse("menu overlaps corner at $scale for $bounds", overlaps(placed, touch))
            }
        }
        val page = PagePlacement(PageId.ofPdfPage(0), 0f, 0f, fullScale / 2f, widthPt = 595f, heightPt = 842f)
        val nearBottom = PageRect(100f, 700f, 300f, 800f)
        val selection = LassoSelection(page.pageId, setOf(StrokeId("a")), nearBottom, nearBottom)
        val box = screenRect(page, selection.box)
        val touch = screenRect(page, selection.cornerTouchArea(page, density))
        val wideMenu = ScreenSize(maxOf(menu.width, box.right - box.left), menu.height)
        val bottomScreen = ScreenSize(box.right + wideMenu.width, box.bottom + 20f)
        val spot = lassoMenuSpot(box, wideMenu, bottomScreen, gap)
        val placed = ScreenBox(spot.x, spot.y, spot.x + wideMenu.width, spot.y + wideMenu.height)
        assertTrue("menu should sit above near bottom", placed.bottom < box.top)
        assertFalse("menu above overlaps corner", overlaps(placed, touch))
    }

    @Test
    fun `inSight and topCentreSpot place Move menu at top centre when selection is off screen`() {
        assertTrue(inSight(ScreenBox(100f, 100f, 200f, 200f), screen))
        assertTrue(inSight(ScreenBox(-50f, 100f, 10f, 200f), screen))
        assertFalse(inSight(ScreenBox(100f, -100f, 200f, 0f), screen))
        assertFalse(inSight(ScreenBox(100f, screen.height, 200f, screen.height + 50f), screen))
        assertFalse(inSight(ScreenBox(screen.width, 100f, screen.width + 50f, 200f), screen))

        assertEquals(MenuSpot(400f, 12f), topCentreSpot(menu, screen, margin = 12f))
    }
}
