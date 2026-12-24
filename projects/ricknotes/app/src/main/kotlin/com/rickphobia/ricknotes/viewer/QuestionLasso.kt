package com.rickphobia.ricknotes.viewer

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.session.PageOffset
import com.rickphobia.ricknotes.core.session.StrokeEdit
import com.rickphobia.ricknotes.core.session.strokesInLoop
import com.rickphobia.ricknotes.ink.InkCopier
import com.rickphobia.ricknotes.ink.LassoSelection
import com.rickphobia.ricknotes.ink.selection
import com.rickphobia.ricknotes.ink.tell
import com.rickphobia.ricknotes.logging.AppLog

// At the panel's width. The line looks the same at every zoom.
private const val DASH_PT = 5f
private const val LINE_PT = 2f
private val PAGE = PageId.ofPdfPage(0)

/**
 * The point a pen down at [point] drags [selected] from, or null when it starts a new loop. With Move
 * on ([placing]) that is the selection's centre, even for a pen down inside it, so the centre lands on
 * the pen.
 */
internal fun lassoDragStart(
    selected: LassoSelection?,
    placing: Boolean,
    point: PagePoint,
): PagePoint? =
    when {
        selected == null -> null
        placing -> selected.bounds.run { PagePoint((left + right) / 2, (top + bottom) / 2) }
        selected.grabbedAt(PAGE, point) -> point
        else -> null
    }

@Composable
internal fun rememberQuestionLasso(
    current: OpenPad,
    number: Int,
): QuestionLasso {
    val context = LocalContext.current
    return remember(current, number) {
        val copier = InkCopier(current.side(number), current.finder(number), tell = context::tell)
        QuestionLasso(current, number, copier)
    }
}

/** A selection belongs to this view. Only completed edits go to the shared Question. */
internal class QuestionLasso(
    private val current: OpenPad,
    private val number: Int,
    val copier: InkCopier,
) {
    private val pad = current.pad
    private var snapshot = pad.question(number)
    private val loop = mutableListOf<PagePoint>()
    private val path = Path()
    private val line =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.BLUE
        }
    private var anchor: PagePoint? = null

    /** Move is on: the next pen down puts the selection there. */
    var placing by mutableStateOf(false)
    var selection by mutableStateOf<LassoSelection?>(null)
        private set

    /** Where the Question is in its view now: the menu follows it. */
    var page by mutableStateOf<PagePlacement?>(null)

    fun refresh(enabled: Boolean) {
        // Undo, redo or another Pane may have changed the selected strokes.
        val latest = pad.question(number)
        if (!enabled || latest !== snapshot) {
            cancel()
            selection = null
            snapshot = latest
        }
    }

    /** The pen came down beside the page. */
    fun clear() {
        cancel()
        selection = null
    }

    /** Selects [strokes], which were just pasted here. */
    fun select(strokes: List<Stroke>) {
        cancel()
        snapshot = pad.question(number)
        selection = strokes.selection()
    }

    fun cancel() {
        loop.clear()
        path.rewind()
        anchor = null
        placing = false
        selection = selection?.copy(drag = PageOffset(0f, 0f))
    }

    fun down(point: PagePoint) {
        anchor = lassoDragStart(selection, placing, point)
        placing = false
        if (anchor == null) {
            selection = null
            path.moveTo(point.x, point.y)
        }
    }

    fun sample(point: PagePoint) {
        val from = anchor
        if (from == null) {
            loop.add(point)
            path.lineTo(point.x, point.y)
        } else {
            val selected = selection ?: return
            val offset = PageOffset(point.x - from.x, point.y - from.y)
            val drag = selected.bounds.keepOnPage(offset, Paper.WIDTH_PT.toFloat(), snapshot.heightPt)
            selection = selected.copy(drag = drag)
        }
    }

    fun finish() {
        if (anchor == null) {
            val inside = strokesInLoop(snapshot.strokes, PAGE, loop)
            selection = inside.selection()
            AppLog.d("Q$number Lasso selected ${inside.size} strokes")
        } else {
            val selected = checkNotNull(selection)
            if (pad.edit(number, selected.ids, StrokeEdit.Move(selected.drag))) {
                snapshot = pad.question(number)
                selection = selected.copy(bounds = selected.shown)
                AppLog.d("Q$number Lasso moved ${selected.ids.size} strokes by ${selected.drag}")
            }
        }
        cancel()
    }

    /** Draws the loop and the selection's box in page points, on a page zoomed to [zoom]. */
    fun draw(
        canvas: Canvas,
        zoom: Float,
    ) {
        if (loop.isEmpty() && selection == null) return
        line.strokeWidth = LINE_PT / zoom
        line.pathEffect = DashPathEffect(floatArrayOf(DASH_PT / zoom, DASH_PT / zoom), 0f)
        canvas.drawPath(path, line)
        selection?.box?.let { canvas.drawRect(it.left, it.top, it.right, it.bottom, line) }
    }

    fun recolour(colour: PenColour) {
        val selected = selection ?: return
        if (pad.edit(number, selected.ids, StrokeEdit.Recolour(colour))) {
            // The strokes are the same ones, so they stay selected.
            snapshot = pad.question(number)
            AppLog.d("Q$number Lasso made ${selected.ids.size} strokes $colour")
            current.revision++
        }
    }

    fun delete() {
        val selected = selection ?: return
        if (pad.erase(number, selected.ids)) {
            AppLog.d("Q$number Lasso deleted ${selected.ids.size} strokes")
            current.revision++
        }
        clear()
    }
}
