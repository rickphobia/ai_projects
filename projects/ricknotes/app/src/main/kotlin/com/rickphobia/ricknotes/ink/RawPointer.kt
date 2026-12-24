package com.rickphobia.ricknotes.ink

import android.view.MotionEvent
import android.view.View
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.touch.PointerKind
import com.rickphobia.ricknotes.core.touch.TouchEvent
import com.rickphobia.ricknotes.core.touch.TouchPhase

/** One pointer of a [MotionEvent], read out as plain values. */
internal data class RawPointer(
    val id: Int,
    val toolType: Int,
    val x: Float,
    val y: Float,
    val pressure: Float,
    val touchMajor: Float,
)

/**
 * The plain events `core`'s touch interpreter reads, one per pointer this [MotionEvent] changed.
 * Takes touch events and the pen's hover events.
 */
internal fun MotionEvent.toTouchEvents(): List<TouchEvent> =
    touchEventsOf(
        actionMasked = actionMasked,
        actionIndex = actionIndex,
        cancelled = flags and MotionEvent.FLAG_CANCELED != 0,
        timeMs = eventTime,
        pointers = List(pointerCount, ::rawPointer),
    )

/**
 * Every point pointer [pointerId] went through in this event, oldest first. Android may batch several into
 * one move, a corner among them, and [toTouchEvents] gives only the newest: whatever follows a path reads it here.
 */
internal fun MotionEvent.pathOf(pointerId: Int): List<ScreenPoint> {
    val pointer = findPointerIndex(pointerId)
    val passed = List(historySize) { ScreenPoint(getHistoricalX(pointer, it), getHistoricalY(pointer, it)) }
    return passed + ScreenPoint(getX(pointer), getY(pointer))
}

/**
 * Asks Android for the points of a stroke or an erase as they come. Otherwise it sends them once a frame, which the
 * pen tip shows as lag, with a guess at where the pen goes next, which takes the Eraser past its corners.
 *
 * Ask when the pen lands and on each move: Android doesn't listen to a landing after a palm's, nor to one that was
 * held for its page ([PenHold]).
 */
internal fun View.askUnbuffered(event: MotionEvent) = requestUnbufferedDispatch(event)

private fun MotionEvent.rawPointer(index: Int) =
    RawPointer(
        getPointerId(index),
        getToolType(index),
        getX(index),
        getY(index),
        getPressure(index),
        getTouchMajor(index),
    )

/**
 * A down or up changes only the pointer at [actionIndex]; a move or hover reports every pointer. A
 * pointer going up with [cancelled] set is one Android decided was unintended, such as a palm (this
 * is how a palm the screen reports reaches apps), so it is cancelled rather than finished.
 *
 * A cancel is one event for the whole gesture. Its pointers can't be matched to the ones that were
 * down: Compose sends views a made-up cancel with a single pointer 0 of unknown tool type.
 */
internal fun touchEventsOf(
    actionMasked: Int,
    actionIndex: Int,
    cancelled: Boolean,
    timeMs: Long,
    pointers: List<RawPointer>,
): List<TouchEvent> {
    fun event(
        pointer: RawPointer,
        phase: TouchPhase,
    ) = TouchEvent(
        pointer.id,
        kindOf(pointer.toolType),
        phase,
        pointer.x,
        pointer.y,
        pointer.pressure.coerceIn(0f, 1f),
        pointer.touchMajor.coerceAtLeast(0f),
        timeMs,
    )

    return when (actionMasked) {
        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
            listOf(event(pointers[actionIndex], TouchPhase.DOWN))
        }

        MotionEvent.ACTION_MOVE -> {
            pointers.map { event(it, TouchPhase.MOVE) }
        }

        MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
            listOf(event(pointers[actionIndex], if (cancelled) TouchPhase.CANCEL else TouchPhase.UP))
        }

        MotionEvent.ACTION_CANCEL -> {
            listOf(event(pointers.first(), TouchPhase.CANCEL_ALL))
        }

        MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
            pointers.map { event(it, TouchPhase.HOVER) }
        }

        MotionEvent.ACTION_HOVER_EXIT -> {
            pointers.map { event(it, TouchPhase.HOVER_EXIT) }
        }

        else -> {
            emptyList()
        }
    }
}

// Only the stylus is a pen. A mouse or an unknown tool counts as a finger, so it never draws.
private fun kindOf(toolType: Int): PointerKind =
    if (toolType == MotionEvent.TOOL_TYPE_STYLUS) PointerKind.PEN else PointerKind.FINGER
