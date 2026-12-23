package com.rickphobia.ricknotes.core.touch

import com.rickphobia.ricknotes.core.ink.ScreenPoint

/**
 * Whether one of an interpreter's [fingers] is being held still. A held finger sends no event of its
 * own, so ask [holdMs] after a [TouchAction.ScrollStart]. Asking changes nothing: the finger can still
 * scroll afterwards. Null [holdMs] means a finger is never held.
 */
class HeldFinger internal constructor(
    private val fingers: Map<Int, Position>,
    private val tap: TapTracker,
    private val hand: HandRejection,
    private val holdMs: Long?,
) {
    /**
     * Where the finger is at [timeMs], or null: it hasn't been down that long, it moved, it was joined
     * by another, it is a resting hand, or the pen is near.
     */
    fun at(timeMs: Long): ScreenPoint? {
        val finger = fingers.values.singleOrNull()
        val held = holdMs != null && tap.heldStill(timeMs, holdMs) && !hand.penNear(timeMs)
        return finger?.takeIf { held }?.let { ScreenPoint(it.x, it.y) }
    }
}
