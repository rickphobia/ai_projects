package com.rickphobia.ricknotes.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LassoEdgeScrollTest {
    private val density = 2f
    private val height = 1000f
    private val band = EDGE_BAND_DP * density
    private val maxSpeed = MAX_EDGE_SCROLL_DP_PER_S * density

    @Test
    fun `edge speed is zero outside the 48 dp bands and ramps to 1000 dp per second at each edge`() {
        assertEquals(0f, edgeScrollSpeed(height / 2f, height, density), TOLERANCE)
        assertEquals(0f, edgeScrollSpeed(band, height, density), TOLERANCE)
        assertEquals(0f, edgeScrollSpeed(height - band, height, density), TOLERANCE)

        assertEquals(-maxSpeed, edgeScrollSpeed(0f, height, density), TOLERANCE)
        assertEquals(-maxSpeed, edgeScrollSpeed(-30f, height, density), TOLERANCE)
        assertEquals(-maxSpeed / 2f, edgeScrollSpeed(band / 2f, height, density), TOLERANCE)

        assertEquals(maxSpeed, edgeScrollSpeed(height, height, density), TOLERANCE)
        assertEquals(maxSpeed, edgeScrollSpeed(height + 30f, height, density), TOLERANCE)
        assertEquals(maxSpeed / 2f, edgeScrollSpeed(height - band / 2f, height, density), TOLERANCE)

        assertEquals(0f, edgeScrollSpeed(0f, 0f, density), TOLERANCE)
    }

    @Test
    fun `grabbed in the middle, moving into either band scrolls at once`() {
        val gate = EdgeScrollGate()
        gate.start(height / 2f, height, density)

        assertEquals(0f, gate.speedAt(height / 2f, height, density), TOLERANCE)
        assertTrue(gate.speedAt(band / 2f, height, density) < 0f)
        assertTrue(gate.speedAt(height - band / 2f, height, density) > 0f)
    }

    @Test
    fun `grabbed in the top band, it waits until leaving the band or moving 8 dp upwards`() {
        val trigger = EDGE_TRIGGER_DP * density
        val gate = EdgeScrollGate()
        gate.start(40f, height, density)

        assertEquals(0f, gate.speedAt(40f, height, density), TOLERANCE)
        assertEquals(0f, gate.speedAt(60f, height, density), TOLERANCE)
        assertEquals(0f, gate.speedAt(40f - trigger + 1f, height, density), TOLERANCE)
        assertTrue(gate.speedAt(40f - trigger, height, density) < 0f)

        // Leaving the band also arms it.
        val left = EdgeScrollGate()
        left.start(40f, height, density)
        assertEquals(0f, left.speedAt(band + 10f, height, density), TOLERANCE)
        assertTrue(left.speedAt(40f, height, density) < 0f)
    }

    @Test
    fun `grabbed in the bottom band, it waits until leaving the band or moving 8 dp downwards`() {
        val trigger = EDGE_TRIGGER_DP * density
        val startY = height - 40f
        val gate = EdgeScrollGate()
        gate.start(startY, height, density)

        assertEquals(0f, gate.speedAt(startY, height, density), TOLERANCE)
        assertEquals(0f, gate.speedAt(startY - 20f, height, density), TOLERANCE)
        assertEquals(0f, gate.speedAt(startY + trigger - 1f, height, density), TOLERANCE)
        assertTrue(gate.speedAt(startY + trigger, height, density) > 0f)

        // Leaving the band also arms it.
        val left = EdgeScrollGate()
        left.start(startY, height, density)
        assertEquals(0f, left.speedAt(height - band - 10f, height, density), TOLERANCE)
        assertTrue(left.speedAt(startY, height, density) > 0f)
    }

    private companion object {
        const val TOLERANCE = 0.01f
    }
}
