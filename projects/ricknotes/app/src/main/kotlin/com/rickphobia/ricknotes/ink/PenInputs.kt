package com.rickphobia.ricknotes.ink

import android.graphics.Matrix
import android.view.MotionEvent
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.StrokeInput
import androidx.ink.strokes.StrokeInputBatch
import com.rickphobia.ricknotes.core.ink.StrokePoint

/**
 * What pointer [pointerId] writes from its [down] on, read just as Jetpack Ink 1.0.0 reads the same events
 * (`StrokeInputPool`), so a stroke kept at pen-up has the points Ink would hand back later. `PenInputsTest` compares
 * the two.
 */
internal class PenInputs(
    down: MotionEvent,
    private val pointerId: Int,
    private val eventToPage: Matrix,
) {
    private val startMs = down.eventTime
    private val inputs = MutableStrokeInputBatch()
    private val fromOneEvent = MutableStrokeInputBatch()
    private val point = FloatArray(2)

    init {
        add(down, down.historySize)
    }

    /** Adds a move, with the points Android batched into it. */
    fun extend(move: MotionEvent) = add(move, 0)

    /** Adds the lift and gives every point; nothing may be added after it. */
    fun finish(up: MotionEvent): StrokeInputBatch {
        add(up, up.historySize)
        return inputs
    }

    // Ink leaves out a point it rejects, such as one at the same place and time as the last. If the first of an
    // event's points doesn't follow on from the stroke so far, it leaves out the whole event.
    private fun add(
        event: MotionEvent,
        firstSample: Int,
    ) {
        val pointer = event.findPointerIndex(pointerId)
        fromOneEvent.clear()
        for (sample in firstSample..event.historySize) {
            runCatching { fromOneEvent.addSample(event, pointer, sample) }
        }
        runCatching { inputs.add(fromOneEvent) }
    }

    // The sample after the last historical one is the event's own.
    private fun MutableStrokeInputBatch.addSample(
        event: MotionEvent,
        pointer: Int,
        sample: Int,
    ) {
        val own = sample == event.historySize

        fun axis(axis: Int) =
            if (own) event.getAxisValue(axis, pointer) else event.getHistoricalAxisValue(axis, pointer, sample)
        point[0] = axis(MotionEvent.AXIS_X)
        point[1] = axis(MotionEvent.AXIS_Y)
        eventToPage.mapPoints(point)
        val isStylus = event.getToolType(pointer) == MotionEvent.TOOL_TYPE_STYLUS
        add(
            type = InputToolType.STYLUS,
            x = point[0],
            y = point[1],
            elapsedTimeMillis = (if (own) event.eventTime else event.getHistoricalEventTime(sample)) - startMs,
            pressure = if (isStylus) axis(MotionEvent.AXIS_PRESSURE).coerceIn(0f, 1f) else StrokeInput.NO_PRESSURE,
        )
    }
}

internal fun StrokeInputBatch.toPoints(): List<StrokePoint> {
    val input = StrokeInput()
    return List(size) { index ->
        populate(index, input)
        val pressure = if (input.hasPressure) input.pressure.coerceIn(0f, 1f) else 1f
        StrokePoint(input.x, input.y, pressure, input.elapsedTimeMillis)
    }
}
