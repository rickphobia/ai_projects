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
 */
internal class DrawnStroke(
    val stroke: Stroke,
    val mesh: InkStroke,
    private var onFirstDraw: (() -> Unit)? = null,
) {
    fun drawn() {
        val firstDraw = onFirstDraw ?: return
        onFirstDraw = null
        firstDraw()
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
