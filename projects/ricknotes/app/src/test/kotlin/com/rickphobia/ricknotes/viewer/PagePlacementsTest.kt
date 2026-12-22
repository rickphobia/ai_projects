package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.ink.pageAt
import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.inkfile.InkPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PagePlacementsTest {
    private val sizes = listOf(PageSize(720, 540), PageSize(595, 842))

    @Test
    fun `each laid-out page is placed after the gap, slid left by the pan, at its zoomed scale`() {
        val visible = listOf(VisiblePage(1, top = -300, height = 4245))

        val placements =
            pagePlacements(
                visible,
                documentPages(InkFile.pdfPages(2), sizes),
                pageWidthPx = 3000,
                gapPx = 20,
                view = ZoomView(2f, panX = 500f),
            )

        assertEquals(
            listOf(PagePlacement(PageId.ofPdfPage(1), left = -480f, top = -300f, 3000f / 595, 595f, 842f)),
            placements,
        )
    }

    @Test
    fun `an Inserted page is placed by its own ID and A4 size, and the PDF page after it keeps its ID`() {
        val inserted = InkPage(PageId("inserted-1"), PageBackground.LINED)
        val pages = documentPages(listOf(InkFile.pdfPages(2)[0], inserted, InkFile.pdfPages(2)[1]), sizes)
        val visible = listOf(VisiblePage(1, top = 0, height = 1415), VisiblePage(2, top = 1423, height = 1415))

        val placements = pagePlacements(visible, pages, pageWidthPx = 1000, gapPx = 8, view = ZoomView(1f, panX = 0f))

        assertEquals(listOf(PageId("inserted-1"), PageId.ofPdfPage(1)), placements.map { it.pageId })
        assertEquals(595f to 842f, placements[0].widthPt to placements[0].heightPt)
    }

    @Test
    fun `a screen point at half size is the same page point as at full width, right up to each edge`() {
        val page = documentPages(InkFile.pdfPages(2), sizes)
        val screen = 1000f

        fun placed(zoom: Float): PagePlacement {
            val width = (screen * zoom).toInt() - 2 * 8
            val view = ZoomView(zoom, panX = 0f).fitTo(screen)
            val visible = listOf(VisiblePage(0, top = 8, height = width * 3 / 4))
            return pagePlacements(visible, page, width, gapPx = 8, view).single()
        }

        val full = placed(1f)
        val half = placed(0.5f)
        assertEquals(258f, half.left)
        assertEquals(742f, half.toScreen(PagePoint(720f, 0f)).x, 0.01f)
        val edges = listOf(PagePoint(0f, 0f), PagePoint(720f, 0f), PagePoint(0f, 540f), PagePoint(720f, 540f))
        val nearEdges = listOf(PagePoint(1f, 270f), PagePoint(719f, 270f), PagePoint(360f, 1f), PagePoint(360f, 539f))
        for (point in edges + nearEdges) {
            for (placement in listOf(full, half)) {
                val back = placement.toPage(placement.toScreen(point))
                assertEquals(point.x, back.x, 0.01f)
                assertEquals(point.y, back.y, 0.01f)
            }
        }
        // Grey on both sides belongs to no page.
        assertNull(pageAt(listOf(half), ScreenPoint(250f, 100f)))
        assertNull(pageAt(listOf(half), ScreenPoint(750f, 100f)))
    }

    @Test
    fun `a laid-out page that was just removed is left out`() {
        val visible = listOf(VisiblePage(1, top = 0, height = 100), VisiblePage(2, top = 108, height = 100))

        val placements =
            pagePlacements(visible, documentPages(InkFile.pdfPages(2), sizes), 1000, 8, ZoomView(1f, panX = 0f))

        assertEquals(listOf(PageId.ofPdfPage(1)), placements.map { it.pageId })
    }
}
