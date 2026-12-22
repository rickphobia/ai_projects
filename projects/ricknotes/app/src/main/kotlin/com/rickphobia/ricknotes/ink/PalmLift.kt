package com.rickphobia.ricknotes.ink

import android.view.MotionEvent

/**
 * Keeps what the pen has written when a palm that landed first lifts mid-stroke. Compose
 * (`MotionEventAdapter.clearOnDeviceChange`) then takes the pen for a new device: at the pen's next
 * move it sends the view a cancel, and nothing more until the pen lifts. The rest of that stroke
 * never arrives, but nothing was unintended, so the cancel is read as the pen lifting.
 *
 * One per view; it reads every touch event the view gets.
 */
internal class PalmLift {
    // The tool that last touched alone. Compose compares the pen with it, so it cuts only a pen that wasn't first.
    private var loneTool = MotionEvent.TOOL_TYPE_UNKNOWN
    private var penLeftAlone = false
    private var penUp: MotionEvent? = null

    /** [event], or the pen lifting where it last was if [event] is Compose cutting its stroke short. */
    fun read(event: MotionEvent): MotionEvent {
        val lifted = penUp
        val cut = cutsPenShort(event.actionMasked, event.actionIndex, List(event.pointerCount, event::getToolType))
        penUp = if (penLeftAlone) event.liftOf(1 - event.actionIndex) else null
        return lifted?.takeIf { cut } ?: event
    }

    /** Whether an event is a cancel straight after a touch that landed before the pen lifted and left it alone. */
    fun cutsPenShort(
        actionMasked: Int,
        actionIndex: Int,
        toolTypes: List<Int>,
    ): Boolean {
        val cut = penLeftAlone && actionMasked == MotionEvent.ACTION_CANCEL
        toolTypes.singleOrNull()?.let { loneTool = it }
        penLeftAlone =
            actionMasked == MotionEvent.ACTION_POINTER_UP &&
            loneTool != MotionEvent.TOOL_TYPE_STYLUS &&
            toolTypes.size == 2 &&
            toolTypes[1 - actionIndex] == MotionEvent.TOOL_TYPE_STYLUS
        return cut
    }
}

/** The pointer at [index] lifting, as an event of its own. */
private fun MotionEvent.liftOf(index: Int): MotionEvent {
    val properties = MotionEvent.PointerProperties().also { getPointerProperties(index, it) }
    val coordinates = MotionEvent.PointerCoords().also { getPointerCoords(index, it) }
    return MotionEvent.obtain(
        downTime,
        eventTime,
        MotionEvent.ACTION_UP,
        1,
        arrayOf(properties),
        arrayOf(coordinates),
        metaState,
        buttonState,
        xPrecision,
        yPrecision,
        deviceId,
        edgeFlags,
        source,
        0,
    )
}
