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
import com.rickphobia.ricknotes.core.session.StrokeResize
import com.rickphobia.ricknotes.core.session.strokesInLoop
import com.rickphobia.ricknotes.ink.InkCopier
import com.rickphobia.ricknotes.ink.LassoSelection
import com.rickphobia.ricknotes.ink.NOT_MOVED
import com.rickphobia.ricknotes.ink.cornerAt
import com.rickphobia.ricknotes.ink.cornerSquare
import com.rickphobia.ricknotes.ink.grabbedAt
import com.rickphobia.ricknotes.ink.selection
import com.rickphobia.ricknotes.ink.tell
import com.rickphobia.ricknotes.logging.AppLog

// At the panel's width. The line looks the same at every zoom.
private const val DASH_PT = 5f
private const val LINE_PT = 2f
private val PAGE = PageId.ofPdfPage(0)

internal enum class LassoGrabKind { MOVE, RESIZE }

internal data class LassoDragStart(
    val kind: LassoGrabKind,
    val from: PagePoint,
)

/**
 * What a pen down at [point] on [page] does with [selected], or null when it starts a new loop. With
 * Move on ([placing]) that drags from the selection's centre, even on the corner or inside, so the
 * centre lands on the pen.
 */
internal fun lassoDragStart(
    selected: LassoSelection?,
    placing: Boolean,
    page: PagePlacement,
    point: PagePoint,
    density: Float,
): LassoDragStart? =
    when {
        selected == null -> {
            null
        }

        placing -> {
            val centre = selected.bounds.run { PagePoint((left + right) / 2, (top + bottom) / 2) }
            LassoDragStart(LassoGrabKind.MOVE, centre)
        }

        selected.cornerAt(page, point, density) -> {
            LassoDragStart(LassoGrabKind.RESIZE, point)
        }

        selected.grabbedAt(page, point, density) -> {
            LassoDragStart(LassoGrabKind.MOVE, point)
        }

        else -> {
            null
        }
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
    private val corner =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.BLUE
        }
    private var drag: LassoDragStart? = null
    private var strokeResize: StrokeResize? = null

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
        drag = null
        strokeResize = null
        placing = false
        selection = selection?.copy(drag = NOT_MOVED, resize = null)
    }

    fun down(
        page: PagePlacement,
        point: PagePoint,
        density: Float,
    ) {
        val started = lassoDragStart(selection, placing, page, point, density)
        drag = started
        placing = false
        if (started == null) {
            strokeResize = null
            selection = null
            path.moveTo(point.x, point.y)
            return
        }
        strokeResize =
            if (started.kind == LassoGrabKind.RESIZE) {
                val selected = checkNotNull(selection)
                val strokes = snapshot.strokes.filter { it.id in selected.ids }
                if (strokes.isEmpty()) null else StrokeResize(strokes, Paper.WIDTH_PT.toFloat(), snapshot.heightPt)
            } else {
                null
            }
    }

    fun sample(point: PagePoint) {
        val from = drag?.from
        if (from == null) {
            loop.add(point)
            path.lineTo(point.x, point.y)
            return
        }
        val selected = selection ?: return
        val offset = PageOffset(point.x - from.x, point.y - from.y)
        val resizing = strokeResize
        selection =
            if (resizing != null) {
                selected.copy(resize = resizing.draggedBy(offset))
            } else {
                selected.copy(drag = selected.bounds.keepOnPage(offset, Paper.WIDTH_PT.toFloat(), snapshot.heightPt))
            }
    }

    fun finish() {
        if (drag == null) {
            val inside = strokesInLoop(snapshot.strokes, PAGE, loop)
            selection = inside.selection()
            AppLog.d("Q$number Lasso selected ${inside.size} strokes")
        } else {
            val selected = checkNotNull(selection)
            val edit = selected.strokeEdit
            if (edit != null && !pad.edit(number, selected.ids, edit)) {
                AppLog.w("Q$number Lasso drag dropped but none of its ${selected.ids.size} strokes are here any more")
                selection = null
            } else {
                if (edit != null) {
                    snapshot = pad.question(number)
                    AppLog.d("Q$number Lasso changed ${selected.ids.size} strokes: $edit")
                }
                selection = selected.settled()
            }
        }
        cancel()
    }

    /** Draws the loop and the selection's box and corner in page points, on [page] zoomed to [zoom]. */
    fun draw(
        canvas: Canvas,
        page: PagePlacement,
        zoom: Float,
        density: Float,
    ) {
        if (loop.isEmpty() && selection == null) return
        line.strokeWidth = LINE_PT / zoom
        line.pathEffect = DashPathEffect(floatArrayOf(DASH_PT / zoom, DASH_PT / zoom), 0f)
        canvas.drawPath(path, line)
        val selected = selection ?: return
        selected.box.let { canvas.drawRect(it.left, it.top, it.right, it.bottom, line) }
        if (selected.holdsSomething) {
            val square = selected.cornerSquare(page.widthPt, snapshot.heightPt, page.pixelsPerPoint, density)
            canvas.drawRect(square.left, square.top, square.right, square.bottom, corner)
        }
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
