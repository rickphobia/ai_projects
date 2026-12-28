package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.InkLanding
import com.rickphobia.ricknotes.core.session.PageOffset
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.StrokeEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LassoLandedTest {
    private val first = PageId.ofPdfPage(0)
    private val second = PageId.ofPdfPage(1)

    @Test
    fun `picture moved on its page moves loopBounds and snipArea to the new spot`() {
        val held = PageRect(10f, 20f, 60f, 50f)
        val target = InkLanding(first, resize = null, offset = PageOffset(30f, 40f))
        val selection =
            LassoSelection(
                pageId = first,
                ids = emptySet(),
                bounds = held,
                loopBounds = held,
                drag = PageOffset(30f, 40f),
                picture = PictureId("p1"),
                landing = target,
            )

        val landed = selection.landed(target, held)
        val expected = PageRect(40f, 60f, 90f, 90f)

        assertEquals(first, landed.pageId)
        assertEquals(expected, landed.bounds)
        assertEquals(expected, landed.loopBounds)
        assertEquals(expected, landed.snipArea)
        assertEquals(NOT_MOVED, landed.drag)
        assertNull(landed.landing)
    }

    @Test
    fun `picture moved to another page moves loopBounds and snipArea to the landed spot`() {
        val held = PageRect(10f, 20f, 90f, 60f)
        val target = InkLanding(second, StrokeEdit.Resize(PagePoint(10f, 20f), 0.5f), PageOffset(100f, 10f))
        val selection =
            LassoSelection(
                pageId = first,
                ids = emptySet(),
                bounds = held,
                loopBounds = held,
                drag = PageOffset(5f, 5f),
                picture = PictureId("p1"),
                landing = target,
            )

        val landed = selection.landed(target, held)
        val expected = target.applyTo(held)

        assertEquals(second, landed.pageId)
        assertEquals(expected, landed.bounds)
        assertEquals(expected, landed.loopBounds)
        assertEquals(expected, landed.snipArea)
        assertEquals(NOT_MOVED, landed.drag)
        assertNull(landed.landing)
    }

    @Test
    fun `ink alone moved on its page keeps the old loopBounds`() {
        val bounds = PageRect(20f, 30f, 80f, 60f)
        val loopBounds = PageRect(10f, 10f, 100f, 90f)
        val target = InkLanding(first, resize = null, offset = PageOffset(40f, 50f))
        val selection =
            LassoSelection(
                pageId = first,
                ids = setOf(StrokeId("s1")),
                bounds = bounds,
                loopBounds = loopBounds,
                drag = PageOffset(40f, 50f),
                landing = target,
            )

        val landed = selection.landed(target, bounds)
        val movedBounds = target.applyTo(bounds)

        assertEquals(first, landed.pageId)
        assertEquals(movedBounds, landed.bounds)
        assertEquals(loopBounds, landed.loopBounds)
        assertEquals(loopBounds.union(movedBounds), landed.snipArea)
        assertEquals(NOT_MOVED, landed.drag)
        assertNull(landed.landing)
    }

    @Test
    fun `ink and pictures moved on their page cover the whole moved box`() {
        val bounds = PageRect(20f, 30f, 60f, 50f)
        val loopBounds = PageRect(10f, 10f, 100f, 100f)
        val held = PageRect(20f, 30f, 130f, 120f)
        val target = InkLanding(first, resize = null, offset = PageOffset(50f, 20f))
        val selection =
            LassoSelection(
                pageId = first,
                ids = setOf(StrokeId("s1")),
                bounds = bounds,
                loopBounds = loopBounds,
                drag = PageOffset(50f, 20f),
                pictures = setOf(PictureId("p1")),
                landing = target,
            )

        val landed = selection.landed(target, held)
        val expectedHeld = target.applyTo(held)

        assertEquals(first, landed.pageId)
        assertEquals(target.applyTo(bounds), landed.bounds)
        assertEquals(expectedHeld, landed.loopBounds)
        assertEquals(expectedHeld, landed.snipArea)
        assertEquals(NOT_MOVED, landed.drag)
        assertNull(landed.landing)
    }

    @Test
    fun `ink and pictures moved to another page cover the whole landed box`() {
        val bounds = PageRect(20f, 30f, 60f, 50f)
        val loopBounds = PageRect(10f, 10f, 100f, 100f)
        val held = PageRect(20f, 30f, 130f, 120f)
        val target = InkLanding(second, StrokeEdit.Resize(PagePoint(20f, 30f), 0.5f), PageOffset(10f, 15f))
        val selection =
            LassoSelection(
                pageId = first,
                ids = setOf(StrokeId("s1")),
                bounds = bounds,
                loopBounds = loopBounds,
                drag = PageOffset(10f, 15f),
                pictures = setOf(PictureId("p1")),
                landing = target,
            )

        val landed = selection.landed(target, held)
        val expectedHeld = target.applyTo(held)

        assertEquals(second, landed.pageId)
        assertEquals(target.applyTo(bounds), landed.bounds)
        assertEquals(expectedHeld, landed.loopBounds)
        assertEquals(expectedHeld, landed.snipArea)
        assertEquals(NOT_MOVED, landed.drag)
        assertNull(landed.landing)
    }
}
