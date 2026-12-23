package com.rickphobia.ricknotes.viewer

import org.junit.Assert.assertEquals
import org.junit.Test

class ZoomViewTest {
    private val viewportWidth = 1000f

    @Test
    fun `pinching out keeps the point under the fingers still sideways`() {
        val step = ZoomView(zoom = 1f, panX = 0f).pinch(pinchAt(focusX = 400f, zoomChange = 2f))

        assertEquals(2f, step.view.zoom)
        // The point 400 px into the page is now 800 px in, so pan 400 px to keep it under x = 400.
        assertEquals(400f, step.view.panX)
    }

    @Test
    fun `pinching out scrolls down so the line under the fingers stays put`() {
        val step =
            ZoomView(
                zoom = 1f,
                panX = 0f,
            ).pinch(pinchAt(focusY = 300f, offsetInFirstPage = 100f, zoomChange = 2f))

        // 400 px below the first page's top becomes 800 px below it.
        assertEquals(400f, step.scrollY)
    }

    @Test
    fun `centred shows the middle of the page, zoomed in or out`() {
        // Pages 3000 px wide: 1000 px off each side of the screen.
        assertEquals(ZoomView(3f, panX = 1000f), ZoomView(3f, panX = 0f).centred(viewportWidth))
        assertEquals(ZoomView(0.5f, panX = -250f), ZoomView(0.5f, panX = 0f).centred(viewportWidth))
    }

    @Test
    fun `zoom stops at the maximum`() {
        val step = ZoomView(zoom = 4f, panX = 0f).pinch(pinchAt(zoomChange = 3f))

        assertEquals(ZoomLimits.MAX, step.view.zoom)
    }

    @Test
    fun `zoom stops at half the screen's width, with the pages centred`() {
        val step = ZoomView(zoom = 1.5f, panX = 200f).pinch(pinchAt(zoomChange = 0.1f))

        // 500 px of pages with 250 px of grey on each side.
        assertEquals(ZoomView(0.5f, panX = -250f), step.view)
    }

    @Test
    fun `below the screen's width the pages stay centred wherever the fingers are or move`() {
        val half = ZoomView(zoom = 0.5f, panX = -250f)

        assertEquals(half, half.panBy(400f, viewportWidth))
        assertEquals(half, half.pinch(pinchAt(focusX = 900f).copy(moveX = -300f)).view)
        assertEquals(-125f, half.pinch(pinchAt(focusX = 900f, zoomChange = 1.5f)).view.panX)
    }

    @Test
    fun `pinching back past the screen's width leaves no grey at the sides`() {
        val step = ZoomView(zoom = 0.5f, panX = -250f).pinch(pinchAt(focusX = 0f, zoomChange = 4f))

        assertEquals(ZoomView(2f, panX = 0f), step.view)
    }

    @Test
    fun `a restored zoom or a resized screen is centred by fitting it`() {
        assertEquals(-250f, ZoomView(0.5f, panX = 0f).fitTo(viewportWidth).panX)
        assertEquals(-125f, ZoomView(0.5f, panX = -250f).fitTo(500f).panX)
        assertEquals(500f, ZoomView(2f, panX = 900f).fitTo(500f).panX)
    }

    @Test
    fun `with the zoom locked a pinch only scrolls and pans`() {
        val pinch = pinchAt(focusX = 400f, focusY = 300f, zoomChange = 0.5f).copy(moveX = 50f, moveY = 70f)

        val step = ZoomView(zoom = 2f, panX = 300f).pinch(pinch.copy(zoomLocked = true))

        assertEquals(ZoomStep(ZoomView(2f, panX = 250f), scrollY = -70f), step)
    }

    @Test
    fun `a pinch past a limit doesn't scroll`() {
        val step = ZoomView(zoom = ZoomLimits.MAX, panX = 0f).pinch(pinchAt(focusY = 300f, zoomChange = 2f))

        assertEquals(0f, step.scrollY)
    }

    @Test
    fun `moving two fingers pans and scrolls with them`() {
        val step = ZoomView(zoom = 2f, panX = 300f).pinch(pinchAt().copy(moveX = 50f, moveY = 70f))

        assertEquals(250f, step.view.panX)
        assertEquals(-70f, step.scrollY)
    }

    @Test
    fun `panning stops at the page's edges`() {
        val view = ZoomView(zoom = 2f, panX = 900f)

        assertEquals(1000f, view.panBy(-500f, viewportWidth).panX)
        assertEquals(0f, view.panBy(5000f, viewportWidth).panX)
    }

    @Test
    fun `a resized screen keeps the same part of the page at its left edge`() {
        assertEquals(ZoomView(zoom = 2f, panX = 250f), ZoomView(zoom = 2f, panX = 500f).afterResize(1000f, 500f))
        assertEquals(ZoomView(zoom = 2f, panX = 750f), ZoomView(zoom = 2f, panX = 500f).afterResize(1000f, 1500f))
        assertEquals(ZoomView(zoom = 0.5f, panX = -125f), ZoomView(zoom = 0.5f, panX = -250f).afterResize(1000f, 500f))
    }

    @Test
    fun `a stored zoom outside the limits is brought back inside them`() {
        assertEquals(ZoomLimits.MAX, ZoomLimits.clamp(40f))
        assertEquals(ZoomLimits.MIN, ZoomLimits.clamp(0.1f))
        assertEquals(ZoomLimits.FILL_WIDTH, ZoomLimits.clamp(Float.NaN))
    }

    private fun pinchAt(
        focusX: Float = 0f,
        focusY: Float = 0f,
        offsetInFirstPage: Float = 0f,
        zoomChange: Float = 1f,
    ) = Pinch(
        focusX = focusX,
        focusY = focusY,
        offsetInFirstPage = offsetInFirstPage,
        zoomChange = zoomChange,
        moveX = 0f,
        moveY = 0f,
        viewportWidth = viewportWidth,
    )
}
