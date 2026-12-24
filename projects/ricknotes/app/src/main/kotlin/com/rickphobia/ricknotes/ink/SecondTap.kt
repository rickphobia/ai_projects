package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.core.ink.ScreenPoint
import kotlin.math.hypot

/** What [SecondTap] needs to know of the touches [T]. */
internal interface TouchSpots<T> {
    fun timeMs(touch: T): Long

    /** Where the only pointer of [touch] is. Null with more than one, and when the gesture is called off. */
    fun single(touch: T): ScreenPoint?
}

/**
 * Drops the second tap of a double tap on a menu. The first one closes the menu, so the second would leave a dot on
 * the page under it, or press a button there. Until a touch that comes that soon moves, nobody can tell it from a
 * stroke, so it is held till then, and a stroke is played from its first point.
 */
internal class SecondTap<T>(
    private val player: TouchPlayer<T>,
    private val spots: TouchSpots<T>,
    private val slopPx: () -> Float,
) {
    private var closedMs: Long? = null
    private val held = mutableListOf<T>()

    /** Whether what may be a stroke waits here. */
    val holdsStroke: Boolean get() = held.any { player.penDown(it) != null }

    fun menuClosed(ms: Long) {
        closedMs = ms
    }

    /** Passes [touch] to [goOn] now, or once it proves to be no tap. */
    fun take(
        touch: T,
        goOn: (T) -> Boolean,
    ): Boolean {
        val holds = if (player.begins(touch)) comesRightAfter(touch) else held.isNotEmpty() && player.inGesture(touch)
        if (!holds || hasMoved(touch)) {
            if (holds) {
                held.forEach { goOn(it) }
                forget()
            }
            return goOn(touch)
        }
        if (player.ends(touch)) forget() else held += player.copy(touch)
        return true
    }

    private fun comesRightAfter(touch: T): Boolean {
        forget()
        val closed = closedMs ?: return false
        closedMs = null
        return spots.timeMs(touch) - closed <= DOUBLE_TAP_MS
    }

    private fun hasMoved(touch: T): Boolean {
        val from = spots.single(held.firstOrNull() ?: touch)
        val at = spots.single(touch)
        return from == null || at == null || hypot(at.x - from.x, at.y - from.y) > slopPx()
    }

    private fun forget() {
        held.forEach(player::recycle)
        held.clear()
    }

    companion object {
        /** Android's own time between the taps of a double tap. */
        const val DOUBLE_TAP_MS = 300L
    }
}
