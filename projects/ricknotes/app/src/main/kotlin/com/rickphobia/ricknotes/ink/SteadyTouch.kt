package com.rickphobia.ricknotes.ink

import android.view.MotionEvent

/**
 * Keeps Compose from cutting a pen's stroke short when a palm that landed first lifts.
 *
 * Compose takes a gesture whose first pointer changes tool for one from a new device: it cancels the
 * gesture and never delivers the rest of it (`AndroidComposeView.hasChangedDevices`). A palm lifting
 * from before the pen does just that. So the window hands Compose a copy in which the first pointer
 * keeps the tool the gesture began with ([dispatch]), and a view that needs to know the pen from a
 * finger reads the real event back ([read]).
 *
 * Main thread only, like every touch.
 */
internal object SteadyTouch {
    private class Sent(
        val real: MotionEvent,
        val copy: MotionEvent,
    )

    private val firstTool = FirstTool()

    // Only while Compose is handling it. Without a change of tool, the copy is the event itself.
    private var sent: Sent? = null

    /** The real event Compose is handling right now, if it came through [dispatch]. */
    val current get() = sent?.real

    /** Hands a window's touch [event] to Compose. */
    fun dispatch(
        event: MotionEvent,
        toCompose: (MotionEvent) -> Boolean,
    ): Boolean {
        val tool = firstTool.shown(event.actionMasked, event.getToolType(0))
        val copy = if (tool == event.getToolType(0)) event else event.withFirstTool(tool)
        sent = Sent(event, copy)
        try {
            return toCompose(copy)
        } finally {
            sent = null
            if (copy !== event) copy.recycle()
        }
    }

    /** Gives [use] the real event behind the [event] Compose sent a view, in that view's coordinates. */
    fun read(
        event: MotionEvent,
        use: (MotionEvent) -> Unit,
    ) {
        // Compose passes on the very event it was given. A cancel it makes up is another one, and stays.
        val real = sent?.takeIf { it.copy === event }?.real ?: return use(event)
        real.shifted(event.x - real.x, event.y - real.y, use)
    }
}

/** Gives [use] this event moved by ([dx], [dy]), and puts it back. */
internal fun MotionEvent.shifted(
    dx: Float,
    dy: Float,
    use: (MotionEvent) -> Unit,
) {
    offsetLocation(dx, dy)
    try {
        use(this)
    } finally {
        offsetLocation(-dx, -dy)
    }
}

/** The tool to show Compose for a gesture's first pointer: the one the gesture began with. */
internal class FirstTool {
    private var began = MotionEvent.TOOL_TYPE_UNKNOWN

    fun shown(
        actionMasked: Int,
        toolType: Int,
    ): Int {
        if (actionMasked == MotionEvent.ACTION_DOWN) began = toolType
        return began
    }
}

// Without the points Android batched since the last event: only the ink views use those, from the real event.
private fun MotionEvent.withFirstTool(toolType: Int): MotionEvent {
    val properties = Array(pointerCount) { MotionEvent.PointerProperties().also { p -> getPointerProperties(it, p) } }
    val coordinates = Array(pointerCount) { MotionEvent.PointerCoords().also { c -> getPointerCoords(it, c) } }
    properties[0].toolType = toolType
    // Made in screen coordinates, then moved, so the copy's raw position is the real one's.
    val windowX = rawX - x
    val windowY = rawY - y
    for (at in coordinates) {
        at.x += windowX
        at.y += windowY
    }
    return MotionEvent
        .obtain(
            downTime,
            eventTime,
            action,
            pointerCount,
            properties,
            coordinates,
            metaState,
            buttonState,
            xPrecision,
            yPrecision,
            deviceId,
            edgeFlags,
            source,
            flags,
        ).apply { offsetLocation(-windowX, -windowY) }
}
