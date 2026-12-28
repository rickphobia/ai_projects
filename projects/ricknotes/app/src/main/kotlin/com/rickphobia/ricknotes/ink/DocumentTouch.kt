package com.rickphobia.ricknotes.ink

import android.graphics.Matrix
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import androidx.ink.authoring.InProgressStrokesView
import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.ink.pageAt
import com.rickphobia.ricknotes.core.scratch.circleBox
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.touch.TouchAction
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.viewer.AskTarget
import com.rickphobia.ricknotes.viewer.CircleAsk

/** What the touch layer asks of the page list when fingers move it. */
internal interface TouchNavigation {
    /** Fingers or the pen touched down: stop any fling. */
    fun stop()

    fun scroll(action: TouchAction.Scroll)

    fun pinch(action: TouchAction.Pinch)

    fun scrollEnd()

    /** One finger is held still at [at]; it may still scroll. True if that offers something: it erases no more. */
    fun held(at: ScreenPoint): Boolean = false

    /** The pen touches or hovers here. */
    fun penSeen() = Unit
}

/**
 * Carries out what `core`'s touch interpreter makes of each touch on an open Document. The pen's
 * strokes, with whichever [penMode] is picked when each starts, are drawn by Jetpack Ink's
 * low-latency [InProgressStrokesView] in page coordinates, and are in [ink], which saves them, the
 * moment the pen lifts ([PenStrokes]), unless one scribbles ink out ([ScribblesErase]). In
 * [PenMode.Erase] the pen instead erases every stroke it touches on the page it went down on, as one
 * undo step per gesture (a finger does the same with Finger erase on), and in [PenMode.Lasso] it works
 * [DocumentInk.lasso]. Neither pen nor finger does anything on a read-only Document.
 */
internal class DocumentTouch(
    private val inProgress: InProgressStrokesView,
    private val ink: DocumentInk,
    private val placements: () -> List<PagePlacement>,
    private val navigation: TouchNavigation,
    private val penMode: () -> PenMode,
    scribbleErases: () -> Boolean,
    private val circleAsk: CircleAsk? = null,
    private val onCirclePage: ((PageId, PageRect, Long) -> (() -> Unit)?)? = null,
) {
    private val kept = ScribblesErase(ink, placements, pixelsPerMm(inProgress.context), scribbleErases)
    private val strokes = PenStrokes(inProgress, kept, System::currentTimeMillis)
    private val eraser = StrokeEraser(ink, placements)
    private val fingers = FingerTouch(ink, placements, navigation, eraser)

    // The page each Lasso gesture went down on, by pointer: a loop or drag stays on that page.
    private val lassos = mutableMapOf<Int, PageId>()

    // The page each Ask circle went down on, keeping its size even if it scrolls out before lift.
    private val askPointers = mutableMapOf<Int, PagePlacement>()

    /** Does what [action] says; [event] is the Android event it came from. */
    fun carryOut(
        view: View,
        event: MotionEvent,
        action: TouchAction,
    ) {
        when (action) {
            is TouchAction.StartStroke -> start(view, event, action)
            is TouchAction.ExtendStroke -> extend(view, event, action.pointerId)
            is TouchAction.EndStroke -> end(event, action.pointerId)
            is TouchAction.CancelStroke -> cancel(event, action.pointerId)
            else -> fingers.carryOut(view, event, action)
        }
    }

    /** Puts back what a finger erased so far, for one that turned out to be held. */
    fun callOff(erase: TouchAction.CancelErase) = eraser.cancel(erase.pointerId)

    /** A finger tapped at [at]: turn Ask circling off, or let go of the Lasso selection outside it. */
    fun tap(at: ScreenPoint) {
        if (circleAsk?.isActive == true) {
            circleAsk.turnOff()
            return
        }
        val selected = ink.lasso.selection ?: return
        val page = pageAt(placements(), at)
        val density = inProgress.resources.displayMetrics.density
        val inside = page != null && selected.hitByTap(page, page.toPage(at), density)
        if (!inside) ink.lasso.clear()
    }

    private fun start(
        view: View,
        event: MotionEvent,
        action: TouchAction.StartStroke,
    ) {
        navigation.stop()
        eraser.cancelAll()
        val page = pageAt(placements(), ScreenPoint(action.x, action.y))
        when {
            circleAsk?.isActive == true -> {
                startCircleAsk(view, event, action, page)
            }

            ink.readOnly -> {
                AppLog.d("pen down on a read-only Document; no stroke")
            }

            page == null -> {
                AppLog.d("pen down outside any page; no stroke")
                // A tap beside the pages is outside any Lasso selection too.
                ink.lasso.clear()
            }

            else -> {
                startOnPage(view, event, action, page)
            }
        }
    }

    private fun startCircleAsk(
        view: View,
        event: MotionEvent,
        action: TouchAction.StartStroke,
        page: PagePlacement?,
    ) {
        // Circling works on a read-only Document and on a page with no ink.
        if (page == null) {
            AppLog.d("pen down outside any page; Ask circling stays on")
            return
        }
        ink.lasso.clear()
        if (askPointers.isEmpty() &&
            circleAsk?.down(AskTarget.Page(page.pageId), page.toPage(ScreenPoint(action.x, action.y))) == true
        ) {
            askPointers[action.pointerId] = page
            view.askUnbuffered(event)
        }
    }

    private fun startOnPage(
        view: View,
        event: MotionEvent,
        action: TouchAction.StartStroke,
        page: PagePlacement,
    ) {
        when (val mode = penMode()) {
            PenMode.Erase -> {
                view.askUnbuffered(event)
                eraser.start(action.pointerId, page, ScreenPoint(action.x, action.y))
            }

            // The Lasso follows one pointer at a time: a second would tangle its loop or drag.
            PenMode.Lasso -> {
                if (lassos.isEmpty()) {
                    lassos[action.pointerId] = page.pageId
                    val density = inProgress.resources.displayMetrics.density
                    ink.lasso.down(page, page.toPage(ScreenPoint(action.x, action.y)), density)
                    if (ink.lasso.loop != null) view.askUnbuffered(event)
                }
            }

            is PenMode.Draw -> {
                startDrawing(view, event, action.pointerId, page, mode.tool)
            }
        }
    }

    private fun startDrawing(
        view: View,
        event: MotionEvent,
        pointerId: Int,
        page: PagePlacement,
        tool: InkTool,
    ) {
        view.askUnbuffered(event)
        // A finished stroke is cut off at its page's edge, so the wet one is too: no tail that
        // vanishes on pen up.
        inProgress.maskPath = outside(page, view.width.toFloat(), view.height.toFloat())
        strokes.start(event, pointerId, page.pageId, tool, page.screenToPage())
    }

    private fun extend(
        view: View,
        event: MotionEvent,
        pointerId: Int,
    ) {
        if (pointerId in askPointers) {
            view.askUnbuffered(event)
            moveCircleAsk(event, pointerId)
            return
        }
        // Dragging a selection needs no more than its newest point each frame.
        if (pointerId !in lassos || ink.lasso.loop != null) view.askUnbuffered(event)
        strokes.extend(event, pointerId)
        moveLasso(event, pointerId)
        eraser.extend(pointerId, event.pathOf(pointerId))
    }

    private fun moveCircleAsk(
        event: MotionEvent,
        pointerId: Int,
    ) {
        val started = askPointers[pointerId] ?: return
        val page = placements().firstOrNull { it.pageId == started.pageId } ?: started
        val path = event.pathOf(pointerId).map(page::toPage)
        circleAsk?.moveTo(AskTarget.Page(started.pageId), path.last(), passed = path.dropLast(1))
    }

    private fun moveLasso(
        event: MotionEvent,
        pointerId: Int,
    ) {
        val pageId = lassos[pointerId] ?: return
        val page = placements().firstOrNull { it.pageId == pageId } ?: return
        val path = event.pathOf(pointerId).map(page::toPage)
        ink.lasso.moveTo(page, path.last(), passed = path.dropLast(1))
    }

    private fun end(
        event: MotionEvent,
        pointerId: Int,
    ) {
        if (pointerId in askPointers) {
            moveCircleAsk(event, pointerId)
            val started = askPointers.remove(pointerId) ?: return
            circleAsk?.up { _, points, liftedMs ->
                val box = circleBox(points, started.widthPt, started.heightPt) ?: return@up null
                onCirclePage?.invoke(started.pageId, box, liftedMs)
            }
            return
        }
        strokes.finish(event, pointerId)
        eraser.end(pointerId, event.pathOf(pointerId))
        moveLasso(event, pointerId)
        if (lassos.remove(pointerId) != null) ink.lasso.up()
    }

    private fun cancel(
        event: MotionEvent,
        pointerId: Int,
    ) {
        if (askPointers.remove(pointerId) != null) {
            circleAsk?.cancel()
            return
        }
        eraser.cancel(pointerId)
        if (lassos.remove(pointerId) != null) ink.lasso.cancel()
        strokes.cancel(event, pointerId)
    }
}

/** Everything on a [width] x [height] screen except the page: where wet ink is hidden. */
private fun outside(
    page: PagePlacement,
    width: Float,
    height: Float,
): Path {
    val corner = page.toScreen(PagePoint(0f, 0f))
    val far = page.toScreen(PagePoint(page.widthPt, page.heightPt))
    return Path().apply {
        fillType = Path.FillType.EVEN_ODD
        addRect(0f, 0f, width, height, Path.Direction.CW)
        addRect(corner.x, corner.y, far.x, far.y, Path.Direction.CW)
    }
}

/** The same mapping as [PagePlacement.toPage], as a matrix for Jetpack Ink. */
private fun PagePlacement.screenToPage(): Matrix =
    Matrix().apply {
        setTranslate(-left, -top)
        postScale(1f / pixelsPerPoint, 1f / pixelsPerPoint)
    }
