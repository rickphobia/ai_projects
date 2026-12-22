package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.ink.LassoSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LassoDragStartTest {
    private val bounds = PageRect(100f, 200f, 300f, 260f)
    private val selected = LassoSelection(PageId.ofPdfPage(0), setOf(StrokeId("a")), bounds, bounds)
    private val centre = PagePoint(200f, 230f)
    private val inside = PagePoint(120f, 210f)
    private val outside = PagePoint(400f, 500f)

    @Test
    fun `with Move on, a destination inside the selection drags it from its centre`() {
        assertEquals(centre, lassoDragStart(selected, placing = true, inside))
    }

    @Test
    fun `with Move on, a destination outside the selection drags it from its centre`() {
        assertEquals(centre, lassoDragStart(selected, placing = true, outside))
    }

    @Test
    fun `with Move off, a grab inside the selection drags it from that point`() {
        assertEquals(inside, lassoDragStart(selected, placing = false, inside))
    }

    @Test
    fun `with Move off, a pen down outside the selection starts a new loop`() {
        assertNull(lassoDragStart(selected, placing = false, outside))
    }

    @Test
    fun `with nothing selected, a pen down starts a new loop`() {
        assertNull(lassoDragStart(null, placing = false, inside))
    }
}
