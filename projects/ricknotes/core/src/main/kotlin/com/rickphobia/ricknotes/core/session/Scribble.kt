package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

// Three times there and back. An "m" has at most five, a "w" four.
private const val FEWEST_SWINGS = 6

// Shading and hatching drawn with care are slower.
private const val SLOWEST_SWING_MS = 200L

// How far the swings go along one line: 1 if exactly, about 0.6 for narrow loops, 0 for circles.
private const val LEAST_ALIGNED = 0.55f

// Ink that is already there is shading only if its swings are this close. Joined writing, as "min", is about 0.6.
private const val SHADING_ALIGNED = 0.8f

// How much of a stroke's length the scribble must cover to take it, and how many of its swings must meet that ink.
private const val LEAST_COVERED = 0.5f
private const val LEAST_ON_INK = 0.5f

// Ink nearer to the scribble's edge than this part of its narrower side may be the outline of what is shaded.
private const val EDGE_SHARE = 0.125f

// A straight line this many swings long is an axis, a wire or a baseline that something is drawn on, not a word.
private const val LINE_SWINGS = 2f

// How far a line drawn by hand may stray from straight, as a part of its length.
private const val MOST_BENT = 0.08f

// The scribble's path is read in steps of this part of its smallest swing, so the pen's jitter is no swing.
private const val STEPS_PER_SWING = 6
private const val SAMPLE_PT = 1f
private const val HALF = 0.5f

/**
 * Which of [strokes] this stroke, just written, scribbles out: none unless it goes back and forth over them quickly,
 * at least [FEWEST_SWINGS] times, each swing [smallestSwingPt] or longer. The highlighter never scribbles out.
 *
 * What is drawn on ink stays ink: nothing is taken if all that is covered is long straight lines, as an axis under a
 * wave, the outline of what is shaded, or close back and forth itself, as shading that is gone over again. [strokes] is
 * asked for only after a scribble.
 */
fun Stroke.scribbledOut(
    strokes: () -> List<Stroke>,
    smallestSwingPt: Float,
): Set<StrokeId> {
    val swings = if (tool == Tool.PEN) swings(smallestSwingPt) else emptyList()
    if (swings.isEmpty() || !swings.areQuick()) return emptySet()
    val swingPt = swings.map { it.lengthPt }.average().toFloat()
    val area = Hull.of(points.map { PagePoint(it.x, it.y) })
    val covered = strokes().filter { it.pageId == pageId && it.id != id && area.shareOf(it) >= LEAST_COVERED }
    val edge = minOf(swingPt, area.sizePt / swingPt) * EDGE_SHARE
    val written =
        covered.filter {
            area.shareOf(it, edge) >= LEAST_COVERED &&
                !it.isLine(swingPt * LINE_SWINGS) &&
                it.swings(smallestSwingPt, SHADING_ALIGNED).isEmpty()
        }
    val onInk = swings.count { swing -> written.any { swing.meets(it, reach = (widthPt + it.widthPt) / 2) } }
    val isScribbledOut = onInk >= swings.size * LEAST_ON_INK
    return if (isScribbledOut) covered.mapTo(mutableSetOf()) { it.id } else emptySet()
}

/** One way of a stroke that goes back and forth, from one turn to the next. */
private class Swing(
    val path: List<StrokePoint>,
    val lengthPt: Float,
) {
    fun meets(
        stroke: Stroke,
        reach: Float,
    ): Boolean =
        path.zipWithNext().any { (from, to) ->
            stroke.comesWithin(reach, PagePoint(from.x, from.y), PagePoint(to.x, to.y))
        }
}

// From the pen's first move on, so resting it before or after changes nothing.
private fun List<Swing>.areQuick(): Boolean =
    last().path.last().elapsedMs - first().path[1].elapsedMs <= size * SLOWEST_SWING_MS

/** The swings of a stroke that is all back and forth along one line; none for any other stroke. */
private fun Stroke.swings(
    smallestPt: Float,
    leastAligned: Float = LEAST_ALIGNED,
): List<Swing> {
    val path = points.apart(smallestPt / STEPS_PER_SWING)
    // Each step's direction is doubled, so that there and back count as the same line.
    var along = 0f
    var across = 0f
    var length = 0f
    for ((from, to) in path.zipWithNext()) {
        val step = hypot(to.x - from.x, to.y - from.y)
        val doubled = 2 * atan2(to.y - from.y, to.x - from.x)
        along += step * cos(doubled)
        across += step * sin(doubled)
        length += step
    }
    if (length < FEWEST_SWINGS * smallestPt || hypot(along, across) < leastAligned * length) return emptyList()
    val line = atan2(across, along) / 2
    val places = path.map { it.x * cos(line) + it.y * sin(line) }
    val swings =
        turns(places, least = smallestPt / 2)
            .zipWithNext()
            .map { (from, to) -> Swing(path.subList(from, to + 1), abs(places[to] - places[from])) }
            .filter { it.lengthPt >= smallestPt }
    return if (swings.size >= FEWEST_SWINGS) swings else emptyList()
}

/** Whether this is one straight line, as straight as a hand draws it, of at least [leastPt]. */
private fun Stroke.isLine(leastPt: Float): Boolean {
    val from = points.first()
    val to = points.last()
    val length = hypot(to.x - from.x, to.y - from.y)
    val ends = PagePoint(from.x, from.y) to PagePoint(to.x, to.y)
    return length >= leastPt &&
        points.all { abs(side(ends.first, ends.second, PagePoint(it.x, it.y))) <= MOST_BENT * length * length }
}

/** These points without those nearer than [stepPt] to the one kept before. */
private fun List<StrokePoint>.apart(stepPt: Float): List<StrokePoint> {
    val kept = mutableListOf(first())
    for (point in this) if (hypot(point.x - kept.last().x, point.y - kept.last().y) >= stepPt) kept += point
    return kept
}

/** Where [places] starts, turns back by at least [least], and ends: the indexes of its lows and highs in turn. */
private fun turns(
    places: List<Float>,
    least: Float,
): List<Int> {
    val turns = mutableListOf(0)
    var furthest = 0
    var way = 0f
    for (index in places.indices) {
        val beyond = places[index] - places[furthest]
        when {
            way == 0f && abs(beyond) >= least -> {
                way = if (beyond > 0) 1f else -1f
                furthest = index
            }

            way != 0f && beyond * way >= 0 -> {
                furthest = index
            }

            way != 0f && -beyond * way >= least -> {
                turns += furthest
                furthest = index
                way = -way
            }
        }
    }
    return turns + furthest
}

/** The smallest shape without dents round some points; its corners go round in one direction. */
private class Hull(
    private val corners: List<PagePoint>,
) {
    private val across = corners.minOf { it.x }..corners.maxOf { it.x }
    private val down = corners.minOf { it.y }..corners.maxOf { it.y }
    private val sides = corners.indices.map { corners[it] to corners[(it + 1) % corners.size] }

    /** In square points. */
    val sizePt: Float = sides.sumOf { (from, to) -> (from.x * to.y - to.x * from.y).toDouble() }.toFloat() / 2

    /** How much of [stroke]'s length is inside and at least [edge] from the sides, from 0 to 1. A dot is in or out. */
    fun shareOf(
        stroke: Stroke,
        edge: Float = 0f,
    ): Float {
        if (isBeside(stroke)) return 0f
        var inside = 0f
        var length = 0f
        for ((from, to) in stroke.points.zipWithNext()) {
            val step = hypot(to.x - from.x, to.y - from.y)
            val samples = ceil(step / SAMPLE_PT).toInt()
            val within =
                (0 until samples).count { sample ->
                    val part = (sample + HALF) / samples
                    holds(PagePoint(from.x + (to.x - from.x) * part, from.y + (to.y - from.y) * part), edge)
                }
            if (samples > 0) inside += step * within / samples
            length += step
        }
        val start = stroke.points.first().let { PagePoint(it.x, it.y) }
        return if (length > 0f) {
            inside / length
        } else if (holds(start, edge)) {
            1f
        } else {
            0f
        }
    }

    private fun holds(
        point: PagePoint,
        edge: Float,
    ): Boolean = sides.all { (from, to) -> side(from, to, point) >= edge * hypot(to.x - from.x, to.y - from.y) }

    // Most of a full page is, so this comes before looking along a stroke.
    private fun isBeside(stroke: Stroke): Boolean =
        stroke.points.all { it.x < across.start } ||
            stroke.points.all { it.x > across.endInclusive } ||
            stroke.points.all { it.y < down.start } ||
            stroke.points.all { it.y > down.endInclusive }

    companion object {
        fun of(points: List<PagePoint>): Hull {
            val sorted = points.distinct().sortedWith(compareBy({ it.x }, { it.y }))
            return Hull(half(sorted).dropLast(1) + half(sorted.asReversed()).dropLast(1))
        }

        private fun half(sorted: List<PagePoint>): List<PagePoint> {
            val half = mutableListOf<PagePoint>()
            for (point in sorted) {
                while (half.size >= 2 &&
                    side(half[half.size - 2], half.last(), point) <= 0
                ) {
                    half.removeAt(half.lastIndex)
                }
                half += point
            }
            return half
        }
    }
}
