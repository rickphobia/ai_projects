package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.ink.LassoSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LassoDragStartTest {
    private val page = PagePlacement(PageId.ofPdfPage(0), 0f, 0f, 1f, widthPt = 595f, heightPt = 842f)
    private val density = 2f
    private val bounds = PageRect(100f, 200f, 300f, 260f)
    private val selected = LassoSelection(page.pageId, setOf(StrokeId("a")), bounds, bounds)
    private val centre = PagePoint(200f, 230f)
    private val inside = PagePoint(120f, 210f)
    private val corner = PagePoint(306f, 266f)
    private val outside = PagePoint(400f, 500f)

    @Test
    fun `with Move on, a destination inside the selection drags it from its centre`() {
        assertEquals(
            LassoDragStart(LassoGrabKind.MOVE, centre),
            lassoDragStart(selected, placing = true, page, inside, density),
        )
    }

    @Test
    fun `with Move on, a destination outside the selection drags it from its centre`() {
        assertEquals(
            LassoDragStart(LassoGrabKind.MOVE, centre),
            lassoDragStart(selected, placing = true, page, outside, density),
        )
    }

    @Test
    fun `with Move on, the corner still moves the selection from its centre`() {
        assertEquals(
            LassoDragStart(LassoGrabKind.MOVE, centre),
            lassoDragStart(selected, placing = true, page, corner, density),
        )
    }

    @Test
    fun `with Move off, a pen down on the corner starts a resize from that point`() {
        assertEquals(
            LassoDragStart(LassoGrabKind.RESIZE, corner),
            lassoDragStart(selected, placing = false, page, corner, density),
        )
    }

    @Test
    fun `with Move off, a grab inside the selection drags it from that point`() {
        assertEquals(
            LassoDragStart(LassoGrabKind.MOVE, inside),
            lassoDragStart(selected, placing = false, page, inside, density),
        )
    }

    @Test
    fun `with Move off, a pen down outside the selection starts a new loop`() {
        assertNull(lassoDragStart(selected, placing = false, page, outside, density))
    }

    @Test
    fun `with nothing selected, a pen down starts a new loop`() {
        assertNull(lassoDragStart(null, placing = false, page, inside, density))
    }
}
