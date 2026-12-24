package com.rickphobia.ricknotes.viewer

import android.view.MotionEvent
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.touch.PointerKind
import com.rickphobia.ricknotes.core.touch.TouchEvent
import com.rickphobia.ricknotes.core.touch.TouchPhase
import java.util.UUID
import androidx.ink.strokes.Stroke as InkStroke

/** A Question is one page, however tall. */
internal val QUESTION_PAGE = PageId.ofPdfPage(0)

/** The stroke being written on Question [number]. The pad hears of it, and grows, only once it is kept. */
internal class QuestionStroke(
    private val pad: ScratchPad,
    private val number: Int,
) {
    private val points = mutableListOf<StrokePoint>()

    /** Adds every point of [pointer] in [event], on a page [scale] pixels a point and scrolled by [offsetPt]. */
    fun sample(
        event: MotionEvent,
        pointer: Int,
        scale: Float,
        offsetPt: Float,
    ) {
        val index = event.findPointerIndex(pointer)

        fun add(
            x: Float,
            y: Float,
            pressure: Float,
            timeMs: Long,
        ) = sample(StrokePoint(x / scale, offsetPt + y / scale, pressure.coerceIn(0f, 1f), timeMs - event.downTime))
        for (i in 0 until event.historySize) {
            add(
                event.getHistoricalX(index, i),
                event.getHistoricalY(index, i),
                event.getHistoricalPressure(index, i),
                event.getHistoricalEventTime(i),
            )
        }
        add(event.getX(index), event.getY(index), event.getPressure(index), event.eventTime)
    }

    fun sample(point: StrokePoint) {
        points += point
    }

    fun keep(
        tool: InkTool,
        nowMs: Long,
    ) {
        val id = StrokeId(UUID.randomUUID().toString())
        pad.add(number, Stroke(id, QUESTION_PAGE, tool.tool, tool.colourArgb, tool.widthPt, nowMs, points.toList()))
        points.clear()
    }

    fun cancel() = points.clear()
}

/**
 * [touches] of an event with [action], ending the stroke of [pen] too when the whole gesture is
 * cancelled: Compose hands a view a bare cancel that has lost the pen's tool type and ID, and a
 * stroke never ended would carry on into the next one.
 */
internal fun endingPen(
    touches: List<TouchEvent>,
    action: Int,
    pen: Int?,
): List<TouchEvent> {
    if (action != MotionEvent.ACTION_CANCEL || pen == null) return touches
    return touches + touches.last().copy(pointerId = pen, kind = PointerKind.PEN, phase = TouchPhase.CANCEL)
}

/**
 * The pen touches or nears this Question, so the finger resting on it is the writing hand and swipes no more.
 * Of a pen on the other Pane a Question hears only moves and the lift.
 */
internal val TouchEvent.penComes: Boolean
    get() = kind == PointerKind.PEN && (phase == TouchPhase.DOWN || phase == TouchPhase.HOVER)

/** The page draws a finished stroke itself, so this view lets go of it at once. */
internal fun InProgressStrokesView.dropFinished() =
    addFinishedStrokesListener(
        object : InProgressStrokesFinishedListener {
            override fun onStrokesFinished(strokes: Map<InProgressStrokeId, InkStroke>) =
                removeFinishedStrokes(strokes.keys)
        },
    )
