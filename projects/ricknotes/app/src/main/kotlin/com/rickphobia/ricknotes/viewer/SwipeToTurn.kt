package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.touch.TouchAction
import com.rickphobia.ricknotes.ink.TouchNavigation
import kotlin.math.abs

private const val SWIPE_MM = 12f

// So little wider than the screen that nobody can see it: a swipe still turns.
private const val WIDEST_ZOOM = 1.05f

/**
 * Moves the pages as [pages] does. One finger that swiped sideways also turns to the Chapter after (1) or
 * before (-1) once it lifts, as a swipe on a Question does. Not while the pages are wider than the screen at [zoom],
 * as the finger moves them sideways then, and not once a second finger or the pen came.
 */
internal class SwipeToTurn(
    private val pages: TouchNavigation,
    private val pixelsPerMm: Float,
    private val zoom: () -> Float,
    private val turn: (Int) -> Unit,
) : TouchNavigation by pages {
    private var across = 0f
    private var down = 0f

    // From when one finger lands until it lifts, a second one lands or the pen comes.
    private var follows = false

    override fun stop() {
        across = 0f
        down = 0f
        follows = true
        pages.stop()
    }

    override fun scroll(action: TouchAction.Scroll) {
        across += action.dx
        down += action.dy
        pages.scroll(action)
    }

    override fun pinch(action: TouchAction.Pinch) {
        follows = false
        pages.pinch(action)
    }

    /** The fingers down are the writing hand's. */
    override fun penSeen() {
        follows = false
    }

    override fun scrollEnd() {
        val swiped = follows && zoom() <= WIDEST_ZOOM && abs(across) > maxOf(abs(down), pixelsPerMm * SWIPE_MM)
        follows = false
        pages.scrollEnd()
        if (swiped) turn(if (across < 0) 1 else -1)
    }
}
