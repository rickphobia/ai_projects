package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.Stroke
import org.junit.Assert.assertEquals
import org.junit.Test

/** Quick back and forth that belongs to a drawing, which must leave what it is drawn on. */
class ScribbleOnDrawingsTest {
    /** At both ends of how big a page is on the tablet. */
    private fun assertStays(
        what: String,
        drawn: Stroke,
        vararg under: Stroke,
    ) {
        for (smallest in listOf(SMALLEST_SWING_PT, SMALLEST_ON_A_WIDE_PAGE_PT)) {
            assertEquals("$what, $smallest pt", emptySet<String>(), drawn.takes(under.toList(), smallest))
        }
    }

    private fun line(
        id: String,
        from: Pair<Float, Float>,
        to: Pair<Float, Float>,
    ) = stroke(id, listOf(from, to))

    @Test
    fun `waves and teeth stay on their axis or wire`() {
        for (longer in listOf(0f, 20f, 100f)) {
            for (tooth in listOf(4f, 5f, 6f, 8f, 10f)) {
                val end = 100f + 10 * tooth
                val axis = line("axis", 100f - longer to 105f, end + longer to 105.5f)

                assertStays("teeth $tooth wide, axis $longer longer", zigzag(100f, end, swings = 10), axis)
            }
        }
    }

    @Test
    fun `a wave stays on an axis that bends a little`() {
        val axis = turns(1).map { (cos, sin) -> 130f - 45f * cos to 104f + 6f * sin }

        assertStays("wave", zigzag(100f, 160f, swings = 10), stroke("axis", axis))
    }

    @Test
    fun `a coil stays on its wire`() {
        val coil = turns(16).mapIndexed { step, (cos, sin) -> 100f + step * 0.3f + 3f * cos to 105f + 10f * sin }

        assertStays("coil", stroke("coil", coil, msPerCorner = 8), line("wire", 97f to 105f, 160f to 105f))
    }

    @Test
    fun `shading up to the edge of a shape leaves its sides`() {
        val corners = listOf(100f to 100f, 130f to 100f, 130f to 118f, 100f to 118f, 100f to 100f)
        val shading = zigzag(left = 100f, right = 130f, top = 100f, bottom = 118f, swings = 9)
        val sides = corners.zipWithNext().mapIndexed { index, (from, to) -> line("side $index", from, to) }

        assertStays("one stroke", shading, stroke("box", corners))
        assertStays("four strokes", shading, *sides.toTypedArray())
    }

    @Test
    fun `hatching under a curve leaves the curve and its axis`() {
        val curve = turns(1).drop(6).mapIndexed { step, (_, sin) -> 100f + 8f * step to 118f - 18f * sin }
        val hatching = (0..16).map { 100f + 3f * it to if (it % 2 == 0) 118f else 118f - 18f * (1 - it / 16f) }

        val axis = line("axis", 98f to 118f, 158f to 118f)

        assertStays("hatching", stroke("hatching", hatching), stroke("curve", curve), axis)
    }

    @Test
    fun `filling in an arrowhead leaves it`() {
        val filling =
            (0..8).map {
                val half = 7f * (1 - it / 12f)
                100f + 1.5f * it to if (it % 2 == 0) 107f + half else 107f - half
            }
        val head = stroke("head", listOf(100f to 100f, 112f to 107f, 100f to 114f))

        assertStays("arrowhead", stroke("filling", filling, msPerCorner = 70), head)
    }

    @Test
    fun `writing on an underline leaves it`() {
        assertStays("mmm", zigzag(100f, 140f, 98f, 110f, swings = 10), line("underline", 98f to 109f, 145f to 109f))
    }
}
