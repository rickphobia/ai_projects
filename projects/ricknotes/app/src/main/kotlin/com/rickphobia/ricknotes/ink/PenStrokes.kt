package com.rickphobia.ricknotes.ink

import android.graphics.Matrix
import android.view.MotionEvent
import android.view.View
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.logging.AppLog
import java.util.UUID
import androidx.ink.strokes.Stroke as InkStroke

// How long a finished stroke may stay in the wet layer waiting for its page to draw it. Long enough
// for a slow frame, short enough that a stroke whose page scrolled away doesn't linger on screen.
private const val HANDOFF_TIMEOUT_MS = 250L

/** Where finished strokes are kept, and what draws them. */
internal interface StrokeList {
    fun add(stroke: DrawnStroke)

    /** Puts [stroke] in the place of the same Stroke while it was wet; false if that is gone, as after an undo. */
    fun dry(stroke: DrawnStroke): Boolean
}

/** What [StrokeList.dry] does. */
internal fun MutableList<DrawnStroke>.replaceWet(stroke: DrawnStroke): Boolean {
    val index = indexOfLast { it.isWet && it.stroke.id == stroke.stroke.id }
    if (index >= 0) set(index, stroke)
    return index >= 0
}

/**
 * The strokes the pen writes in [view], Jetpack Ink's low-latency layer. Each is in [strokes] the moment the pen
 * lifts: Ink hands a stroke back only some frames later, and never if its view goes first. Until then the wet layer
 * goes on drawing it, so it is never drawn twice, which the see-through highlighter would show.
 */
internal class PenStrokes(
    private val view: InProgressStrokesView,
    private val strokes: StrokeList,
    private val clockMs: () -> Long,
) : InProgressStrokesFinishedListener {
    // By pointer.
    private val writing = mutableMapOf<Int, Writing>()

    // Kept, but not yet handed back by Ink.
    private val wet = mutableMapOf<InProgressStrokeId, DrawnStroke>()
    private val handoff = WetInkHandoff<InProgressStrokeId>(view::removeFinishedStrokes)

    private class Writing(
        val id: InProgressStrokeId,
        val pageId: PageId,
        val tool: InkTool,
        val drawnAtMs: Long,
        val inputs: PenInputs,
    )

    init {
        view.addFinishedStrokesListener(this)
        view.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit

                override fun onViewDetachedFromWindow(v: View) = dryAll()
            },
        )
    }

    fun start(
        event: MotionEvent,
        pointerId: Int,
        pageId: PageId,
        tool: InkTool,
        eventToPage: Matrix,
    ) {
        val id = view.startStroke(event, pointerId, tool.brush(), eventToPage)
        writing[pointerId] = Writing(id, pageId, tool, clockMs(), PenInputs(event, pointerId, eventToPage))
    }

    fun isWriting(pointerId: Int): Boolean = pointerId in writing

    /** Does nothing for a pointer that isn't writing, like [finish] and [cancel]. */
    fun extend(
        event: MotionEvent,
        pointerId: Int,
    ) {
        val stroke = writing[pointerId] ?: return
        view.addToStroke(event, pointerId, stroke.id)
        stroke.inputs.extend(event)
    }

    fun finish(
        event: MotionEvent,
        pointerId: Int,
    ) {
        val stroke = writing.remove(pointerId) ?: return
        view.finishStroke(event, pointerId, stroke.id)
        val inputs = stroke.inputs.finish(event)
        if (inputs.isEmpty()) {
            AppLog.w("dropped a stroke with no points on page ${stroke.pageId.value}")
            return
        }
        val kept =
            Stroke(
                id = StrokeId(UUID.randomUUID().toString()),
                pageId = stroke.pageId,
                tool = stroke.tool.tool,
                colourArgb = stroke.tool.colourArgb,
                widthPt = stroke.tool.widthPt,
                drawnAtMs = stroke.drawnAtMs,
                points = inputs.toPoints(),
            )
        val drawn = DrawnStroke.wet(kept) { InkStroke(stroke.tool.brush(), inputs) }
        wet[stroke.id] = drawn
        strokes.add(drawn)
    }

    fun cancel(
        event: MotionEvent,
        pointerId: Int,
    ) {
        writing.remove(pointerId)?.let { view.cancelStroke(it.id, event) }
    }

    override fun onStrokesFinished(strokes: Map<InProgressStrokeId, InkStroke>) {
        for ((id, mesh) in strokes) handedBack(id, mesh)
    }

    /** Lets the page draw a stroke, and takes it out of the wet layer once the page has. */
    private fun handedBack(
        id: InProgressStrokeId,
        mesh: InkStroke,
    ) {
        val stroke = wet.remove(id)
        // Posted, so it runs after the page's draw and the wet copy is gone from the next frame.
        val dry = stroke?.let { DrawnStroke(it.stroke, mesh) { view.post { handoff.drawnByPage(id) } } }
        if (dry != null && strokes.dry(dry)) {
            handoff.handedOff(id)
            view.postDelayed({ handoff.timedOut(id) }, HANDOFF_TIMEOUT_MS)
        } else {
            view.removeFinishedStrokes(setOf(id))
        }
    }

    // The wet layer is gone, and what it still held with it: from now on the page draws those strokes.
    private fun dryAll() {
        for (stroke in wet.values) strokes.dry(stroke.dried())
        wet.clear()
    }
}

private fun InkTool.brush() = inkBrush(tool, colourArgb, widthPt)
