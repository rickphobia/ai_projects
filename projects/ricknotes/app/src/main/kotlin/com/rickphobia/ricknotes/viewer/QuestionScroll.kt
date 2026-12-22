package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.scratch.ScratchPad

/** Scrolls Question [number] of [pad], which fills the width of its view, and keeps the place in [scrolls]. */
internal class QuestionScroll(
    private val pad: ScratchPad,
    private val number: Int,
    private val scrolls: QuestionScrolls,
) {
    private var widthPx = 0
    private var heightPx = 0

    /** Called after each move. */
    var moved: () -> Unit = {}

    /** Pixels in a PDF point: 0 until the view has a width. */
    val scale get() = widthPx.toFloat() / Paper.WIDTH_PT

    /** How far down the Question the top of the view is, in PDF points. */
    val offsetPt get() = scrolls[number]

    fun resize(
        widthPx: Int,
        heightPx: Int,
    ) {
        this.widthPx = widthPx
        this.heightPx = heightPx
    }

    /**
     * Moves [pixels] down, stopping at the ends. Nothing moves before the view has a width or once
     * the Question is gone.
     */
    fun by(pixels: Float) {
        if (widthPx <= 0 || number !in pad.ids) return
        val limit = (pad.question(number).heightPt - heightPx / scale).coerceAtLeast(0f)
        scrolls[number] = (offsetPt + pixels / scale).coerceIn(0f, limit)
        moved()
    }
}
