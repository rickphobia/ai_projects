package com.rickphobia.ricknotes.viewer

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.withClip
import androidx.core.graphics.withMatrix
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.ink.copiedInk
import com.rickphobia.ricknotes.ink.showDragged
import com.rickphobia.ricknotes.ink.toMesh
import com.rickphobia.ricknotes.ink.withFaint
import androidx.ink.strokes.Stroke as InkStroke

private const val EDGE_DP = 2f
private const val BAR_DP = 4f
private const val ASK_DASH_PT = 5f
private const val ASK_LINE_PT = 2f

/** Draws Question [number] of [pad] as its view shows it, with what [lasso] has selected and any [circleAsk] loop. */
internal class QuestionDrawing(
    private val pad: ScratchPad,
    private val number: Int,
    private val lasso: QuestionLasso,
    private val density: Float,
    private val circleAsk: CircleAsk? = null,
) {
    private val renderer = CanvasStrokeRenderer.create()
    private val pageToView = Matrix()
    private val dragMatrix = Matrix()
    private val draggedToView = Matrix()
    private val meshes = mutableMapOf<StrokeId, InkStroke?>()
    private val edge = Paint().apply { color = Color.GRAY }
    private val askPath = Path()
    private val askLine =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.BLUE
        }

    var strokes = emptyList<Stroke>()
        private set

    // Those that reach into the asked question. Usually none, so its band doesn't draw a long working again.
    private var overAsked = emptySet<StrokeId>()

    fun refresh() {
        // Moving (including undo and redo) replaces a stroke but keeps its ID.
        val previous = strokes.associateBy { it.id }
        val question = pad.question(number)
        strokes = question.drawingOrder()
        meshes.keys.retainAll(strokes.mapTo(mutableSetOf()) { it.id })
        for (stroke in strokes) {
            if (previous[stroke.id] !== stroke) meshes[stroke.id] = stroke.toMesh()
        }
        val headPt = question.asked?.headPt ?: 0f
        overAsked =
            strokes
                .filter { stroke -> stroke.points.any { it.y - stroke.widthPt < headPt } }
                .mapTo(mutableSetOf()) { it.id }
    }

    /** Draws both of [bands] in a view [width] wide, with [head] in the upper one and without what is [erased]. */
    fun draw(
        canvas: Canvas,
        bands: QuestionBands,
        head: AskedHead?,
        erased: Set<StrokeId>,
        width: Float,
    ) {
        drawBand(canvas, bands.working, width) { drawInk(it, strokes, erased) }
        val asked = pad.question(number).asked ?: return
        val dragged = lasso.selection?.ids.orEmpty()
        drawBand(canvas, bands.asked, width) {
            head?.draw(it, asked.headPt)
            drawInk(it, strokes.filter { stroke -> stroke.id in overAsked || stroke.id in dragged }, erased)
        }
        drawEdge(canvas, bands.asked, width)
    }

    private fun drawBand(
        canvas: Canvas,
        band: QuestionScroll,
        width: Float,
        content: (Canvas) -> Unit,
    ) {
        val page = band.page ?: return
        pageToView.setScale(page.pixelsPerPoint, page.pixelsPerPoint)
        pageToView.postTranslate(page.left, page.top)
        // The paper goes on below the page's bottom, where writing makes it grow.
        canvas.withClip(page.left, band.topPx, page.left + page.widthPx, band.bottomPx) {
            drawColor(Color.WHITE)
            withMatrix(pageToView) {
                val zoom = page.widthPx / width
                content(this)
                lasso.draw(this, page, zoom = zoom, density = this@QuestionDrawing.density)
                drawAskLoop(this, zoom)
            }
        }
    }

    private fun drawAskLoop(
        canvas: Canvas,
        zoom: Float,
    ) {
        val loop = circleAsk?.loop?.takeIf { it.target == AskTarget.Question(number) } ?: return
        val points = loop.points
        if (points.isEmpty()) return
        askPath.rewind()
        askPath.moveTo(points.first().x, points.first().y)
        for (i in 1 until points.size) askPath.lineTo(points[i].x, points[i].y)
        askLine.strokeWidth = ASK_LINE_PT / zoom
        askLine.pathEffect = DashPathEffect(floatArrayOf(ASK_DASH_PT / zoom, ASK_DASH_PT / zoom), 0f)
        canvas.drawPath(askPath, askLine)
    }

    private fun drawInk(
        canvas: Canvas,
        strokes: List<Stroke>,
        erased: Set<StrokeId>,
    ) {
        val selected = lasso.selection
        if (selected != null) {
            dragMatrix.reset()
            dragMatrix.showDragged(selected)
            draggedToView.set(pageToView)
            draggedToView.showDragged(selected)
        }
        canvas.withFaint(strokes, copiedInk.leaving, { it.id }) { stroke ->
            val mesh = meshes[stroke.id]?.takeUnless { stroke.id in erased } ?: return@withFaint
            if (selected != null && stroke.id in selected.ids) {
                canvas.withMatrix(dragMatrix) {
                    renderer.draw(canvas, mesh, draggedToView)
                }
            } else {
                renderer.draw(canvas, mesh, pageToView)
            }
        }
    }

    // Where the asked question ends for now, and a bar when it has more: a picture cut off at a gap looks whole.
    private fun drawEdge(
        canvas: Canvas,
        asked: QuestionScroll,
        width: Float,
    ) {
        val bottom = asked.bottomPx
        canvas.drawRect(0f, bottom - EDGE_DP * density, width, bottom, edge)
        val page = asked.page ?: return
        val whole = asked.toPt * page.pixelsPerPoint
        if (whole <= bottom + 1) return
        val top = -page.top / whole * bottom
        canvas.drawRect(width - BAR_DP * density, top, width, top + bottom / whole * bottom, edge)
    }
}

private val PagePlacement.widthPx get() = widthPt * pixelsPerPoint
