package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.Stroke

/** One thing the Lasso does to every stroke it holds. Each stroke keeps its ID and its place in the drawing order. */
sealed interface StrokeEdit {
    fun applyTo(stroke: Stroke): Stroke

    data class Move(
        val offset: PageOffset,
    ) : StrokeEdit {
        override fun applyTo(stroke: Stroke): Stroke = stroke.movedBy(offset)
    }

    /** A stroke stays as see-through as it was, so the text under a highlighter can still be read. */
    data class Recolour(
        val colour: PenColour,
    ) : StrokeEdit {
        override fun applyTo(stroke: Stroke): Stroke =
            stroke.copy(colourArgb = (stroke.colourArgb and ALPHA) or (colour.argb and ALPHA.inv()))
    }

    /** Makes points and width [scale] times as big, from [corner], which stays where it is. */
    data class Resize(
        val corner: PagePoint,
        val scale: Float,
    ) : StrokeEdit {
        override fun applyTo(stroke: Stroke): Stroke =
            stroke.copy(
                widthPt = stroke.widthPt * scale,
                points = stroke.points.map { it.copy(x = scaled(it.x, corner.x), y = scaled(it.y, corner.y)) },
            )

        fun applyTo(box: PageRect): PageRect =
            PageRect(
                scaled(box.left, corner.x),
                scaled(box.top, corner.y),
                scaled(box.right, corner.x),
                scaled(box.bottom, corner.y),
            )

        private fun scaled(
            position: Float,
            from: Float,
        ) = from + (position - from) * scale
    }

    private companion object {
        const val ALPHA = 0xFF shl 24
    }
}

// A resized selection's longer side is never under this: about 3.5 mm, so the pen can still grab it.
private const val MIN_BOX_PT = 10f

// The thinnest and thickest a resize leaves a stroke: a hairline still seen at 1x, and four highlighter lines.
private const val MIN_WIDTH_PT = 0.3f
private const val MAX_WIDTH_PT = 48f

/**
 * The pen dragging the bottom-right corner of the box round [strokes] on a [pageWidthPt] x
 * [pageHeightPt] page. The box keeps its shape and its top-left corner, and never grows past the page.
 * One already past a limit keeps its size or comes back, but goes no further.
 */
class StrokeResize(
    strokes: List<Stroke>,
    pageWidthPt: Float,
    pageHeightPt: Float,
) {
    private val box = requireNotNull(boundsOf(strokes)) { "no strokes to resize" }
    private val width = box.right - box.left
    private val height = box.bottom - box.top
    private val smallest =
        maxOf(MIN_BOX_PT / maxOf(width, height), MIN_WIDTH_PT / strokes.minOf { it.widthPt }).coerceAtMost(1f)
    private val largest =
        minOf(
            (pageWidthPt - box.left) / width,
            (pageHeightPt - box.top) / height,
            MAX_WIDTH_PT / strokes.maxOf { it.widthPt },
        ).coerceAtLeast(1f)

    /** The size with the corner dragged [drag] from where it was. */
    fun draggedBy(drag: PageOffset): StrokeEdit.Resize {
        // Measured along the box's diagonal, so the height of a flat underline doesn't make it jump.
        val grown = (drag.dx * width + drag.dy * height) / (width * width + height * height)
        val scale = (1f + grown).coerceIn(smallest, largest)
        // A thick stroke along the top or left edge has its box past the page, and would shrink off it.
        val shrinking = scale < 1f
        val left = if (shrinking) maxOf(box.left, 0f) else box.left
        val top = if (shrinking) maxOf(box.top, 0f) else box.top
        return StrokeEdit.Resize(PagePoint(left, top), scale)
    }
}
