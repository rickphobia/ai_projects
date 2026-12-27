package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.touch.TouchAction
import com.rickphobia.ricknotes.core.touch.TouchEvent
import kotlin.math.abs

private const val SWIPE_MM = 12f

/**
 * Moves a Question the way the fingers on it say: the one of its [bands] the first finger came down on. One finger
 * scrolls that, sideways too while it is wider than its view, and otherwise swipes to the Question before or after
 * with [switch]. Two fingers pinch it and move it, or only move it while [zoomLocked].
 */
internal class QuestionFingers(
    private val bands: QuestionBands,
    private val pixelsPerMm: Float,
    private val zoomLocked: () -> Boolean,
    private val switch: (Int) -> Unit,
) {
    // Where the finger that may still turn out to swipe came down.
    private var origin: TouchEvent? = null
    private var follows = false
    private var scroll = bands.working
    private var pinched = false

    /** The pen writes here, so the fingers down are the writing hand's and move nothing more until they lift. */
    fun penCame() {
        origin = null
        follows = false
        settle()
    }

    fun handle(
        action: TouchAction,
        pointer: TouchEvent,
    ) {
        if (action == TouchAction.ScrollStart) {
            origin = pointer
            follows = true
            // The pen or a palm may have cut the last pinch short.
            settle()
            scroll = bands.bandAt(ScreenPoint(pointer.x, pointer.y))
        }
        if (!follows) return
        // A second finger or a rejected palm can't finish or call off the first finger's swipe.
        val start = origin?.takeIf { it.pointerId == pointer.pointerId }
        when (action) {
            is TouchAction.Pinch -> {
                origin = null
                pinched = true
                scroll.pinch(action, zoomLocked())
            }

            is TouchAction.Scroll -> {
                move(action, start, pointer)
            }

            TouchAction.ScrollEnd -> {
                origin = null
                settle()
                if (start != null) swipe(pointer.x - start.x, pointer.y - start.y)
            }

            // A tap instead of a scroll that ended. The fingers may have moved a little.
            TouchAction.Undo, TouchAction.Redo -> {
                origin = null
                settle()
            }

            is TouchAction.Reject -> {
                if (start != null) origin = null
            }

            // The pen is near. A resting finger may shift meanwhile, and that is no part of a swipe.
            TouchAction.Ignore -> {
                if (start != null) origin = pointer
            }

            else -> {}
        }
    }

    private fun settle() {
        if (pinched) scroll.pinchEnds()
        pinched = false
    }

    private fun move(
        action: TouchAction.Scroll,
        start: TouchEvent?,
        pointer: TouchEvent,
    ) {
        if (scroll.isWide) return scroll.by(down = -action.dy, right = -action.dx)
        val swipes = start != null && abs(pointer.y - start.y) <= abs(pointer.x - start.x)
        if (!swipes) scroll.by(down = -action.dy)
    }

    // The travel counts right through the lift, including a fast swipe's last unbatched sample.
    private fun swipe(
        dx: Float,
        dy: Float,
    ) {
        if (scroll.isWide) return
        if (abs(dx) > maxOf(abs(dy), pixelsPerMm * SWIPE_MM)) switch(if (dx < 0) 1 else -1)
    }
}
