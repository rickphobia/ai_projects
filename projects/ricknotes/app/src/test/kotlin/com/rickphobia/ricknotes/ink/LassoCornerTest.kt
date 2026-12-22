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

class LassoCornerTest {
    private val page = PagePlacement(PageId.ofPdfPage(0), 0f, 0f, 1f, widthPt = 595f, heightPt = 842f)

    private fun selected(
        bounds: PageRect,
        ids: Set<StrokeId> = setOf(StrokeId("a")),
    ) = LassoSelection(page.pageId, ids, bounds, bounds)

    @Test
    fun `a pen down on the corner of selected strokes resizes and elsewhere in the box doesn't`() {
        val selection = selected(PageRect(100f, 100f, 300f, 200f))

        assertTrue(selection.cornerAt(page, PagePoint(306f, 206f)))
        assertTrue(selection.cornerAt(page, PagePoint(295f, 195f)))
        assertFalse(selection.cornerAt(page, PagePoint(280f, 150f)))
        assertFalse(selection.cornerAt(page.copy(pageId = PageId.ofPdfPage(1)), PagePoint(306f, 206f)))
    }

    @Test
    fun `most of a small box still moves it`() {
        val selection = selected(PageRect(100f, 100f, 110f, 110f))

        assertTrue(selection.cornerAt(page, PagePoint(114f, 114f)))
        assertFalse(selection.cornerAt(page, PagePoint(105f, 105f)))
        assertFalse(selection.cornerAt(page, PagePoint(114f, 98f)))
    }

    @Test
    fun `the corner of strokes by the page's edge is on the page, where the pen can reach it`() {
        val selection = selected(PageRect(500f, 800f, 594f, 841f))

        assertEquals(PagePoint(595f, 842f), selection.corner(page.widthPt, page.heightPt))
        assertTrue(selection.cornerAt(page, PagePoint(585f, 832f)))
    }

    @Test
    fun `a loop round no strokes has no corner to drag`() {
        assertFalse(selected(PageRect(100f, 100f, 300f, 200f), ids = emptySet()).cornerAt(page, PagePoint(306f, 206f)))
    }
}
