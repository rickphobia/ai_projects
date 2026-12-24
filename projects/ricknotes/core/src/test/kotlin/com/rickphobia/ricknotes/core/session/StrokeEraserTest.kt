package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

class StrokeEraserTest {
    private val page = PageId.ofPdfPage(0)

    // A horizontal line from (0, y) to (100, y), 2 pt wide.
    private fun line(
        id: String,
        pageId: PageId = page,
        y: Float = 50f,
    ) = Stroke(
        StrokeId(id),
        pageId,
        Tool.PEN,
        0,
        widthPt = 2f,
        drawnAtMs = 0,
        points = listOf(StrokePoint(0f, y, 0.5f, 0), StrokePoint(100f, y, 0.5f, 10)),
    )

    private fun touched(
        strokes: List<Stroke>,
        from: PagePoint,
        to: PagePoint = from,
    ) = strokesTouched(strokes, page, from, to, radiusPt = 3f).map { it.id.value }

    @Test
    fun `the eraser touches a stroke within its reach plus half the stroke's width`() {
        assertEquals(listOf("a"), touched(listOf(line("a")), PagePoint(50f, 54f)))
        assertEquals(emptyList<String>(), touched(listOf(line("a")), PagePoint(50f, 54.1f)))
    }

    @Test
    fun `a fast swipe across a stroke touches it even with no sample near it`() {
        assertEquals(listOf("a"), touched(listOf(line("a")), PagePoint(50f, 0f), PagePoint(50f, 100f)))
    }

    @Test
    fun `only strokes on the eraser's page are touched`() {
        val strokes = listOf(line("a"), line("b", pageId = PageId.ofPdfPage(1)), line("c", y = 80f))

        assertEquals(listOf("a"), touched(strokes, PagePoint(10f, 50f)))
    }

    @Test
    fun `a one-point stroke is a dot that can be touched`() {
        val dot = line("dot").copy(points = listOf(StrokePoint(20f, 20f, 0.5f, 0)))

        assertEquals(listOf("dot"), touched(listOf(dot), PagePoint(23f, 21f)))
    }

    @Test
    fun `the eraser touches exactly the strokes that come within its reach`() {
        val random = Random(98)

        fun point() = PagePoint(random.nextFloat() * 60, random.nextFloat() * 60)
        var near = 0
        repeat(2_000) {
            val corners = List(3) { point() }
            val stroke = line("a").copy(points = corners.map { StrokePoint(it.x, it.y, 0.5f, 0) })
            val from = point()
            val to = point()
            val apart = corners.zipWithNext().minOf { (a, b) -> apart(along(a, b), along(from, to)) }
            // Measured in small steps, so too close to the limit it can't tell.
            if (abs(apart - REACH) < 0.5f) return@repeat
            assertEquals("$apart apart", apart < REACH, touched(listOf(stroke), from, to).isNotEmpty())
            if (apart < REACH) near++
        }
        assertTrue("both kinds were tried: $near", near in 200..1_800)
    }

    private fun along(
        from: PagePoint,
        to: PagePoint,
    ) = List(STEPS + 1) {
        PagePoint(from.x + (to.x - from.x) * it / STEPS, from.y + (to.y - from.y) * it / STEPS)
    }

    private fun apart(
        one: List<PagePoint>,
        other: List<PagePoint>,
    ) = one.minOf { a -> other.minOf { b -> hypot(a.x - b.x, a.y - b.y) } }

    private companion object {
        /** The eraser's 3 pt and half the width of [line]. */
        const val REACH = 4f
        const val STEPS = 100
    }
}
