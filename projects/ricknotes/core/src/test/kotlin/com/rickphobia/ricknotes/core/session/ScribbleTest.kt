package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class ScribbleTest {
    private val page = PageId.ofPdfPage(0)

    private fun stroke(
        id: String,
        corners: List<Pair<Float, Float>>,
        msPerCorner: Long = 100,
    ): Stroke {
        val points = mutableListOf(StrokePoint(corners[0].first, corners[0].second, 0.5f, 0))
        corners.zipWithNext().forEachIndexed { index, (from, to) ->
            for (step in 1..STEPS) {
                val part = step.toFloat() / STEPS
                val x = from.first + (to.first - from.first) * part
                val y = from.second + (to.second - from.second) * part
                points += StrokePoint(x, y, 0.5f, index * msPerCorner + msPerCorner * step / STEPS)
            }
        }
        return Stroke(StrokeId(id), page, Tool.PEN, 0, widthPt = 1.5f, drawnAtMs = 0, points)
    }

    /** Up and down between [top] and [bottom], [swings] times, going right from [left] to [right]. */
    private fun zigzag(
        left: Float = 98f,
        right: Float = 142f,
        top: Float = 96f,
        bottom: Float = 114f,
        swings: Int = 12,
    ): Stroke {
        val corners =
            (0..swings).map { left + (right - left) * it / swings to if (it % 2 == 0) bottom else top }
        return stroke("scribble", corners)
    }

    private fun circle(
        id: String,
        x: Float,
        y: Float,
        radius: Float,
    ) = stroke(id, (0..24).map { x + radius * cos(it * PI.toFloat() / 12) to y + radius * sin(it * PI.toFloat() / 12) })

    /** Letters 10 pt high from (100, 100) to (140, 110): l, o, t with its bar, o. */
    private val word =
        listOf(
            stroke("l", listOf(102f to 98f, 102f to 110f)),
            circle("o", 113f, 106f, 4f),
            stroke("t", listOf(124f to 98f, 124f to 110f)),
            stroke("bar", listOf(120f to 102f, 128f to 102f)),
            circle("o2", 135f, 106f, 4f),
        )
    private val wholeWord = setOf("l", "o", "t", "bar", "o2")

    private fun Stroke.takes(strokes: List<Stroke>) = scribbledOut(strokes, SMALLEST_SWING_PT).map { it.value }.toSet()

    private fun Stroke.turned(degrees: Float): Stroke {
        val angle = degrees * PI.toFloat() / 180
        val turned =
            points.map { it.copy(x = it.x * cos(angle) - it.y * sin(angle), y = it.x * sin(angle) + it.y * cos(angle)) }
        return copy(points = turned)
    }

    @Test
    fun `a quick zigzag over a word takes the whole word`() {
        assertEquals(wholeWord, zigzag().takes(word))
    }

    @Test
    fun `it does so in any direction`() {
        for (degrees in 0 until 360 step 15) {
            val turned = word.map { it.turned(degrees.toFloat()) }
            assertEquals("turned by $degrees", wholeWord, zigzag().turned(degrees.toFloat()).takes(turned))
        }
    }

    @Test
    fun `sideways over the word it does too`() {
        val corners = (0..8).map { (if (it % 2 == 0) 97f else 143f) to 96f + 2f * it }

        assertEquals(wholeWord, stroke("scribble", corners).takes(word))
    }

    @Test
    fun `round turns, uneven swings and a shaky pen still make a scribble`() {
        repeat(50) { seed ->
            val random = Random(seed)
            val points =
                (0..240).map { step ->
                    val at = step / 240f
                    val height = 9f + random.nextFloat() - 0.5f
                    StrokePoint(
                        x = 98f + 44f * at + (random.nextFloat() - 0.5f) * 0.4f,
                        y = 105f + height * cos(at * 11 * PI.toFloat()),
                        pressure = 0.5f,
                        elapsedMs = step * 5L,
                    )
                }

            assertEquals("seed $seed", wholeWord, zigzag().copy(points = points).takes(word))
        }
    }

    @Test
    fun `resting the pen before it lifts changes nothing`() {
        val scribble = zigzag()
        val rested = scribble.points + scribble.points.last().copy(elapsedMs = 9_000)

        assertEquals(wholeWord, scribble.copy(points = rested).takes(word))
    }

    @Test
    fun `it takes only the ink it covers`() {
        assertEquals(setOf("l", "o"), zigzag(right = 118f, swings = 8).takes(word))
    }

    @Test
    fun `a long line it covers a part of stays`() {
        val underline = stroke("underline", listOf(0f to 111f, 300f to 111f))

        assertEquals(wholeWord, zigzag().takes(word + underline))
    }

    @Test
    fun `a dot under it goes too`() {
        val dot = stroke("dot", listOf(130f to 100f, 130f to 100f)).let { it.copy(points = it.points.take(1)) }

        assertEquals(wholeWord + "dot", zigzag().takes(word + dot))
    }

    @Test
    fun `beside the word it takes nothing`() {
        assertEquals(emptySet<String>(), zigzag(top = 114f, bottom = 132f).takes(word))
        assertEquals(emptySet<String>(), zigzag(left = 150f, right = 190f).takes(word))
    }

    @Test
    fun `ink on another page stays`() {
        val elsewhere = word.map { it.copy(pageId = PageId.ofPdfPage(1)) }

        assertEquals(emptySet<String>(), zigzag().takes(elsewhere))
    }

    @Test
    fun `it needs six swings`() {
        assertEquals(emptySet<String>(), zigzag(swings = 5).takes(word))
        assertEquals(wholeWord, zigzag(swings = 6, left = 90f, right = 150f, top = 80f, bottom = 130f).takes(word))
    }

    @Test
    fun `slow shading over ink stays`() {
        val scribble = zigzag()
        val slow = scribble.points.map { it.copy(elapsedMs = it.elapsedMs * 3) }

        assertEquals(emptySet<String>(), scribble.copy(points = slow).takes(word))
    }

    @Test
    fun `small swings stay, as filling in an arrowhead`() {
        val arrowhead = stroke("head", listOf(100f to 100f, 106f to 104f, 100f to 108f))

        assertEquals(emptySet<String>(), zigzag(99f, 107f, 99f, 108f).takes(listOf(arrowhead)))
    }

    @Test
    fun `the highlighter takes nothing`() {
        assertEquals(emptySet<String>(), zigzag().copy(tool = Tool.HIGHLIGHTER).takes(word))
    }

    @Test
    fun `shading inside a shape leaves its outline`() {
        val corners = listOf(97f to 95f, 143f to 95f, 143f to 115f, 97f to 115f, 97f to 95f)

        assertEquals(emptySet<String>(), zigzag().takes(listOf(stroke("box", corners))))
    }

    @Test
    fun `a resistor drawn over its wire stays`() {
        val wire = stroke("wire", listOf(98f to 105f, 142f to 105f))
        // Teeth of 60 degrees.
        val resistor = zigzag(left = 100f, right = 100f + 8 * 18f / 1.732f, swings = 8)

        assertEquals(emptySet<String>(), resistor.takes(listOf(wire)))
    }

    @Test
    fun `circles over a word stay`() {
        val points =
            (0..96).map {
                120f + 22f *
                    cos(
                        it * PI.toFloat() / 12,
                    ) to 105f + 12f * sin(it * PI.toFloat() / 12)
            }

        assertEquals(emptySet<String>(), stroke("circles", points, msPerCorner = 10).takes(word))
    }

    @Test
    fun `a big scribble that hardly meets the ink stays`() {
        val dash = stroke("dash", listOf(100f to 200f, 110f to 200f))

        assertEquals(emptySet<String>(), zigzag(80f, 380f, 150f, 250f, swings = 30).takes(listOf(dash)))
    }

    @Test
    fun `shading gone over again, or hatched across, stays`() {
        val shading = zigzag().copy(id = StrokeId("shading"))
        val across = stroke("across", (0..8).map { (if (it % 2 == 0) 97f else 143f) to 95f + 2.5f * it })

        assertEquals(emptySet<String>(), zigzag().takes(listOf(shading)))
        assertEquals(emptySet<String>(), across.takes(listOf(shading)))
    }

    @Test
    fun `a zigzag left on a word goes with the word`() {
        assertEquals(wholeWord + "left", zigzag().takes(word + zigzag().copy(id = StrokeId("left"))))
    }

    @Test
    fun `handwriting over a word stays`() {
        val m = stroke("m", listOf(100f to 112f, 101f to 98f, 110f to 112f, 119f to 98f, 120f to 112f))
        val dot = zigzag().let { it.copy(points = it.points.take(1)) }

        assertEquals(emptySet<String>(), m.takes(word))
        assertEquals(emptySet<String>(), dot.takes(word))
        assertEquals(emptySet<String>(), stroke("strike", listOf(95f to 105f, 145f to 105f)).takes(word))
    }

    @Test
    fun `flicking exactly along one line takes nothing and doesn't crash`() {
        val corners = (0..8).map { 120f to if (it % 2 == 0) 90f else 120f }

        assertEquals(emptySet<String>(), stroke("line", corners).takes(emptyList()))
        assertEquals(emptySet<String>(), stroke("line", corners).takes(word))
    }

    @Test
    fun `a random line never crashes it`() {
        repeat(500) { seed ->
            val random = Random(seed)
            val corners = List(1 + random.nextInt(30)) { random.nextInt(60).toFloat() to random.nextInt(60).toFloat() }
            val scribble = stroke("random", if (corners.size == 1) corners + corners else corners)
            val taken = scribble.takes(word)
            assertEquals(taken, taken.intersect(wholeWord))
        }
    }

    private companion object {
        const val STEPS = 10

        /** 3 mm on the tablet with an A4 page as wide as its screen. */
        const val SMALLEST_SWING_PT = 10f
    }
}
