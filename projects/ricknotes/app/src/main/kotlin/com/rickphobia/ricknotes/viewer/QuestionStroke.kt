package com.rickphobia.ricknotes.viewer

import android.graphics.Matrix
import android.graphics.Path
import android.view.MotionEvent
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.touch.PointerKind
import com.rickphobia.ricknotes.core.touch.TouchEvent
import com.rickphobia.ricknotes.core.touch.TouchPhase
import com.rickphobia.ricknotes.ink.scribbledOut
import java.util.UUID
import androidx.ink.strokes.Stroke as InkStroke

/** A Question is one page, however tall. */
internal val QUESTION_PAGE = PageId.ofPdfPage(0)

/** The stroke being written on Question [number]. The pad hears of it, and grows, only once it is kept. */
internal class QuestionStroke(
    private val pad: ScratchPad,
    private val number: Int,
) {
    /** The screen's, while scribbling over ink erases it; null keeps every stroke. */
    var pixelsPerMm: Float? = null
    private var writtenOn: PagePlacement? = null
    private val points = mutableListOf<StrokePoint>()

    /** Adds every point of [pointer] in [event] that [shows], where it is on [page]. */
    fun sample(
        event: MotionEvent,
        pointer: Int,
        page: PagePlacement,
        shows: (ScreenPoint) -> Boolean,
    ) {
        val index = event.findPointerIndex(pointer)
        writtenOn = page

        fun add(
            x: Float,
            y: Float,
            pressure: Float,
            timeMs: Long,
        ) {
            val on = ScreenPoint(x, y)
            if (!shows(on)) return
            val at = page.toPage(on)
            sample(StrokePoint(at.x, at.y, pressure.coerceIn(0f, 1f), timeMs - event.downTime))
        }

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

    /** Keeps the stroke, or erases what it scribbles out. */
    fun keep(
        tool: InkTool,
        nowMs: Long,
    ) {
        val id = StrokeId(UUID.randomUUID().toString())
        val written = Stroke(id, QUESTION_PAGE, tool.tool, tool.colourArgb, tool.widthPt, nowMs, points.toList())
        val page = writtenOn
        val perMm = pixelsPerMm
        val scribbles = page != null && perMm != null
        val out = if (scribbles) scribbledOut(written, { pad.question(number).strokes }, page, perMm) else emptySet()
        if (out.isEmpty()) pad.add(number, written) else pad.erase(number, out)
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

/**
 * What of a view [width] x [height] shows no ink written on this page in [band]: left and right of the page, and
 * the other band unless the page goes on there ([joined]). Null when there is no such place.
 */
internal fun PagePlacement.outside(
    width: Float,
    height: Float,
    band: QuestionScroll,
    joined: Boolean,
): Path? {
    val right = left + widthPt * pixelsPerPoint
    if (joined && left <= 0f && right >= width) return null
    return Path().apply {
        if (!joined) {
            addRect(0f, 0f, width, band.topPx, Path.Direction.CW)
            addRect(0f, band.bottomPx, width, height, Path.Direction.CW)
        }
        addRect(0f, 0f, left, height, Path.Direction.CW)
        addRect(right, 0f, width, height, Path.Direction.CW)
    }
}

/** The same mapping as [PagePlacement.toPage], as a matrix for Jetpack Ink. */
internal fun PagePlacement.viewToPage() =
    Matrix().apply {
        setTranslate(-left, -top)
        postScale(1 / pixelsPerPoint, 1 / pixelsPerPoint)
    }
