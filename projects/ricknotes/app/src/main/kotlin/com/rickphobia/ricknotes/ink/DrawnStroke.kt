package com.rickphobia.ricknotes.ink

import androidx.ink.brush.Brush
import androidx.ink.brush.InputToolType
import androidx.ink.brush.StockBrushes
import androidx.ink.strokes.MutableStrokeInputBatch
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.logging.AppLog
import androidx.ink.strokes.Stroke as InkStroke

// The smallest detail a stroke's outline keeps, in PDF points. A page is drawn 4 to 20 px per point
// (1x to 5x), so this is under half a pixel even at 5x.
private const val EPSILON_PT = 0.02f

/** The brush a Stroke of [tool], [colourArgb] and [widthPt] is drawn with, wet or saved. */
internal fun inkBrush(
    tool: Tool,
    colourArgb: Int,
    widthPt: Float,
): Brush {
    val family =
        when (tool) {
            Tool.PEN -> StockBrushes.pressurePen()
            Tool.HIGHLIGHTER -> StockBrushes.highlighter()
        }
    return Brush.createWithColorIntArgb(family, colourArgb, widthPt, EPSILON_PT)
}

/**
 * A finished Stroke, with the mesh Jetpack Ink built for it so it isn't rebuilt every frame.
 * [onFirstDraw] runs once, after its page has drawn it for the first time.
 * While it [isWet], the wet layer still shows it and its page must not draw it as well.
 */
internal class DrawnStroke private constructor(
    val stroke: Stroke,
    private val lazyMesh: Lazy<InkStroke>,
    val isWet: Boolean,
    private var onFirstDraw: (() -> Unit)?,
) {
    constructor(stroke: Stroke, mesh: InkStroke, onFirstDraw: (() -> Unit)? = null) :
        this(stroke, lazyOf(mesh), isWet = false, onFirstDraw)

    val mesh: InkStroke by lazyMesh

    /** The same Stroke for its page to draw, with the wet layer gone. */
    fun dried() = DrawnStroke(stroke, lazyMesh, isWet = false, onFirstDraw = null)

    fun drawn() {
        val firstDraw = onFirstDraw ?: return
        onFirstDraw = null
        firstDraw()
    }

    companion object {
        /** A Stroke still in the wet layer. [mesh] is built only if something else draws it, such as a thumbnail. */
        fun wet(
            stroke: Stroke,
            mesh: () -> InkStroke,
        ) = DrawnStroke(stroke, lazy(LazyThreadSafetyMode.SYNCHRONIZED, mesh), isWet = true, onFirstDraw = null)
    }
}

/**
 * Rebuilds the mesh of a saved Stroke from its points, as Jetpack Ink drew it when it was wet, or
 * null if Ink rejects them: one stroke that can't be drawn must not keep the Document from opening.
 * It stays in the Ink file either way. Ink's native code reports a rejected input as an
 * IllegalArgumentException, IllegalStateException or plain RuntimeException depending on the check,
 * so all of them are caught.
 */
@Suppress("TooGenericExceptionCaught")
internal fun Stroke.toMesh(): InkStroke? =
    try {
        val inputs = MutableStrokeInputBatch()
        addTo(inputs)
        InkStroke(inkBrush(tool, colourArgb, widthPt), inputs)
    } catch (e: RuntimeException) {
        AppLog.e("can't draw saved stroke ${id.value} on page ${pageId.value}; it is kept but not shown", e)
        null
    }

private fun Stroke.addTo(inputs: MutableStrokeInputBatch) {
    for (point in inkInputPoints(points)) {
        inputs.add(
            type = InputToolType.STYLUS,
            x = point.x,
            y = point.y,
            elapsedTimeMillis = point.elapsedMs,
            pressure = point.pressure,
        )
    }
}
