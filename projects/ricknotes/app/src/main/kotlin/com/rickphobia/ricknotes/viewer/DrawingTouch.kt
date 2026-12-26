package com.rickphobia.ricknotes.viewer

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Whose a finger on a drawing is: the page's, which moves the machine, or the panel's, which scrolls.
 * The page tells for the place under the finger whether the panel may scroll from there. Only an up or
 * down drag scrolls, so a slider still goes sideways. Once decided it stays until the finger lifts.
 */
internal class DrawingTouch(
    private val slopPx: Float,
) {
    enum class Owner { UNDECIDED, PAGE, PANEL }

    var owner = Owner.UNDECIDED
        private set
    private var touch = 0
    private var mayScroll: Boolean? = null
    private var startX = 0f
    private var startY = 0f
    private var x = 0f
    private var y = 0f

    /** A finger lands. Returns the touch's number, for [answered]. */
    fun down(
        x: Float,
        y: Float,
    ): Int {
        owner = Owner.UNDECIDED
        mayScroll = null
        startX = x
        startY = y
        moved(x, y)
        return ++touch
    }

    fun moved(
        x: Float,
        y: Float,
    ) {
        this.x = x
        this.y = y
        decide()
    }

    /** The page's answer for [touch]. One that comes after the next touch began is of no use. */
    fun answered(
        touch: Int,
        mayScroll: Boolean,
    ) {
        if (touch != this.touch) return
        this.mayScroll = mayScroll
        decide()
    }

    private fun decide() {
        if (owner != Owner.UNDECIDED) return
        val across = abs(x - startX)
        val along = abs(y - startY)
        when (mayScroll) {
            null -> {}

            false -> {
                owner = Owner.PAGE
            }

            true -> {
                if (hypot(across, along) > slopPx) owner = if (along > across) Owner.PANEL else Owner.PAGE
            }
        }
    }
}
