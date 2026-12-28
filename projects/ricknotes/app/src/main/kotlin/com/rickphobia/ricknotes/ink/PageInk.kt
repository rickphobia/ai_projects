package com.rickphobia.ricknotes.ink

import android.graphics.Matrix
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import androidx.core.graphics.withMatrix
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.viewer.AskTarget
import com.rickphobia.ricknotes.viewer.CircleAsk
import android.graphics.Canvas as NativeCanvas

// The Lasso's loop and selection box are drawn dashed, so they never look like ink.
private val LASSO_LINE = 2.dp
private const val DASH_PX = 12f
private const val SELECTION_FILL_ALPHA = 0.08f

// Of 255: still readable, and plainly not like the ink that stays.
internal const val FAINT_ALPHA = 80

/**
 * Draws the finished strokes of [ink] on page [pageId] over it, with the Lasso's loop or selection
 * if they are on this page. Strokes are in PDF points, so scaling them by the page's drawn width
 * keeps them on the same spot of the page at any zoom. Ink past the page's edge is cut off, as it
 * will be in an exported PDF.
 */
@Composable
internal fun PageInk(
    ink: DocumentInk,
    pageId: PageId,
    pageWidthPt: Float,
    renderer: CanvasStrokeRenderer,
    circleAsk: CircleAsk? = null,
) {
    val strokes = ink.on(pageId).filterNot { it.isWet }
    val loop = ink.lasso.loop?.takeIf { it.pageId == pageId }
    val askLoop = circleAsk?.loop?.takeIf { it.target == AskTarget.Page(pageId) }
    // Derived, so a drag doesn't recompose the page: a selected Picture needs its box on a page with no strokes.
    val selectedHere by remember(pageId) { derivedStateOf { ink.lasso.selection?.pageId == pageId } }
    val nothingToDraw = strokes.isEmpty() && !selectedHere
    if (nothingToDraw && loop == null && askLoop == null) return
    val accent = MaterialTheme.colorScheme.primary
    Canvas(modifier = Modifier.fillMaxSize().clipToBounds()) {
        // Read while drawing, not composing, so a drag redraws the page without recomposing it.
        val selection = ink.lasso.selection?.takeIf { it.pageId == pageId }
        val pixelsPerPoint = size.width / pageWidthPt
        val pageToBox = Matrix().apply { setScale(pixelsPerPoint, pixelsPerPoint) }
        // A selection being dragged is drawn where the pen has it, not yet where it is saved.
        val draggedIds = selection?.ids.orEmpty()
        val draggedToBox = Matrix(pageToBox).apply { selection?.let(::showDragged) }
        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            native.withFaint(strokes, copiedInk.leaving, { it.stroke.id }) {
                val transform = if (it.stroke.id in draggedIds) draggedToBox else pageToBox
                // The renderer uses the transform to pick its detail but leaves applying it to us.
                native.withMatrix(transform) { renderer.draw(native, it.mesh, transform) }
                it.drawn()
            }
        }
        val line =
            Stroke(width = LASSO_LINE.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(DASH_PX, DASH_PX)))
        selection?.box?.let { box ->
            val topLeft = Offset(box.left * pixelsPerPoint, box.top * pixelsPerPoint)
            val boxSize = Size((box.right - box.left) * pixelsPerPoint, (box.bottom - box.top) * pixelsPerPoint)
            drawRect(accent.copy(alpha = SELECTION_FILL_ALPHA), topLeft, boxSize)
            drawRect(accent, topLeft, boxSize, style = line)
            if (selection.holdsSomething) {
                val square = selection.cornerSquare(pageWidthPt, size.height / pixelsPerPoint, pixelsPerPoint, density)
                drawRect(
                    accent,
                    Offset(square.left * pixelsPerPoint, square.top * pixelsPerPoint),
                    Size((square.right - square.left) * pixelsPerPoint, (square.bottom - square.top) * pixelsPerPoint),
                )
            }
        }
        loop?.let { drawLoop(it.points.toList(), pixelsPerPoint, accent, line) }
        askLoop?.let { drawLoop(it.points.toList(), pixelsPerPoint, accent, line) }
    }
}

/** Draws each of [strokes] with [draw]: those [leaving], cut and not pasted yet, faint and on top. */
internal fun <T> NativeCanvas.withFaint(
    strokes: List<T>,
    leaving: Set<StrokeId>,
    idOf: (T) -> StrokeId,
    draw: (T) -> Unit,
) {
    val (faint, plain) = strokes.partition { idOf(it) in leaving }
    plain.forEach(draw)
    if (faint.isEmpty()) return
    val layer = saveLayerAlpha(null, FAINT_ALPHA)
    faint.forEach(draw)
    restoreToCount(layer)
}

internal fun Matrix.showDragged(selection: LassoSelection) {
    preTranslate(selection.drag.dx, selection.drag.dy)
    selection.resize?.let { preScale(it.scale, it.scale, it.corner.x, it.corner.y) }
}

private fun DrawScope.drawLoop(
    points: List<PagePoint>,
    pixelsPerPoint: Float,
    colour: Color,
    line: Stroke,
) {
    val path = Path()
    points.forEachIndexed { i, point ->
        if (i == 0) {
            path.moveTo(point.x * pixelsPerPoint, point.y * pixelsPerPoint)
        } else {
            path.lineTo(point.x * pixelsPerPoint, point.y * pixelsPerPoint)
        }
    }
    drawPath(path, colour, style = line)
}
