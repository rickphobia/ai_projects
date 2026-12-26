package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val STEPS = 10

/** 3 mm on the tablet with an A4 page as wide as its screen. */
internal const val SMALLEST_SWING_PT = 10f

/** 3 mm with the page 250 mm wide. */
internal const val SMALLEST_ON_A_WIDE_PAGE_PT = 7.1f

/** A pen going straight from corner to corner. */
internal fun stroke(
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
    return Stroke(StrokeId(id), PageId.ofPdfPage(0), Tool.PEN, 0, widthPt = 1.5f, drawnAtMs = 0, points)
}

/** Up and down between [top] and [bottom], [swings] times, going right from [left] to [right]. */
internal fun zigzag(
    left: Float = 98f,
    right: Float = 142f,
    top: Float = 96f,
    bottom: Float = 114f,
    swings: Int = 12,
): Stroke {
    val corners = (0..swings).map { left + (right - left) * it / swings to if (it % 2 == 0) bottom else top }
    return stroke("scribble", corners)
}

internal fun circle(
    id: String,
    x: Float,
    y: Float,
    radius: Float,
) = stroke(id, turns(2).map { (cos, sin) -> x + radius * cos to y + radius * sin })

/** The cosine and sine of [halves] half turns, twelve to each. */
internal fun turns(halves: Int): List<Pair<Float, Float>> =
    (0..12 * halves).map { cos(it * PI.toFloat() / 12) to sin(it * PI.toFloat() / 12) }

internal fun Stroke.takes(
    strokes: List<Stroke>,
    smallestSwingPt: Float = SMALLEST_SWING_PT,
): Set<String> = scribbledOut({ strokes }, smallestSwingPt).map { it.value }.toSet()
