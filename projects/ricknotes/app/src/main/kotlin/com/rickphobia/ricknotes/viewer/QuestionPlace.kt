package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.Paper

/**
 * How a Question shows: its point ([leftPt], [topPt]), in PDF points, is at the top left of the panel, and at
 * [zoom] 1 it fills the panel's width. Nothing here is in pixels, so a panel that gets another size keeps the place.
 * Below 1 the page is narrower than the panel and centred, so [leftPt] is minus the space beside it.
 */
data class QuestionPlace(
    val topPt: Float = 0f,
    val leftPt: Float = 0f,
    val zoom: Float = ZoomLimits.FILL_WIDTH,
) {
    companion object {
        /** A place read from storage, brought inside the limits, or null when these are no numbers of one. */
        fun of(
            topPt: Float,
            leftPt: Float,
            zoom: Float,
        ): QuestionPlace? {
            if (listOf(topPt, leftPt, zoom).any { !it.isFinite() } || topPt < 0) return null
            val inLimits = ZoomLimits.clamp(zoom)
            // In a panel as many pixels wide as the page has points.
            val view = ZoomView(inLimits, leftPt * inLimits).fitTo(Paper.WIDTH_PT.toFloat())
            return QuestionPlace(topPt, view.panX / inLimits, inLimits)
        }
    }
}
