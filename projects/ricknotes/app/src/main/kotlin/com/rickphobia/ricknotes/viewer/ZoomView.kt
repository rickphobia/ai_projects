package com.rickphobia.ricknotes.viewer

/** How far a Document zooms. 1 is the page filling the screen's width. */
object ZoomLimits {
    /** Half the screen's width: more pages in view at once. */
    const val MIN = 0.5f

    /** Where a Document opens the first time. */
    const val FILL_WIDTH = 1f

    // At 5x a slide's smallest labels (R₂ subscripts) are finger-sized on the 12.7" screen.
    const val MAX = 5f

    fun clamp(zoom: Float): Float = if (zoom.isNaN()) FILL_WIDTH else zoom.coerceIn(MIN, MAX)
}

/**
 * One step of a two-finger gesture, in screen pixels. [focusX] and [focusY] are the point between
 * the fingers, [offsetInFirstPage] is how far the top of the screen is below the top of the first
 * page showing, and [moveX]/[moveY] is how far the fingers moved together. With [zoomLocked] the
 * fingers only move the pages.
 */
data class Pinch(
    val focusX: Float,
    val focusY: Float,
    val offsetInFirstPage: Float,
    val zoomChange: Float,
    val moveX: Float,
    val moveY: Float,
    val viewportWidth: Float,
    val zoomLocked: Boolean = false,
)

/** A pinch's outcome: the new view, and how far to scroll the page list down. */
data class ZoomStep(
    val view: ZoomView,
    val scrollY: Float,
)

/**
 * The zoom and sideways pan of an open Document. The page list is [zoom] times the screen's width
 * and [panX] pixels of it are scrolled off the left edge. Below 1x the list is narrower than the
 * screen and centred, so [panX] is minus the space to its left.
 */
data class ZoomView(
    val zoom: Float,
    val panX: Float,
) {
    /** Zooms about the point between the fingers, so that point stays under them, and follows their move. */
    fun pinch(pinch: Pinch): ZoomStep {
        val newZoom = if (pinch.zoomLocked) zoom else ZoomLimits.clamp(zoom * pinch.zoomChange)
        val factor = newZoom / zoom
        // Everything below the first page's top grows by the same factor (the gaps between pages
        // don't, which is a few pixels of drift at most).
        val scrollY = (pinch.offsetInFirstPage + pinch.focusY) * (factor - 1) - pinch.moveY
        val newPanX = (panX + pinch.focusX) * factor - pinch.focusX - pinch.moveX
        return ZoomStep(
            view = ZoomView(newZoom, clampPan(newPanX, newZoom, pinch.viewportWidth)),
            scrollY = scrollY,
        )
    }

    /** Pans sideways by a finger moving [dx] pixels, stopping at the page's edges. */
    fun panBy(
        dx: Float,
        viewportWidth: Float,
    ): ZoomView = copy(panX = clampPan(panX - dx, zoom, viewportWidth))

    /** This view with the middle of the page in the middle of a screen [viewportWidth] wide. */
    fun centred(viewportWidth: Float): ZoomView = copy(panX = viewportWidth * (zoom - 1) / 2)

    /** This view with its pan made right for a screen [viewportWidth] wide: a new one, or one just resized. */
    fun fitTo(viewportWidth: Float): ZoomView = panBy(0f, viewportWidth)

    /** This view after the screen went from [oldWidth] to [newWidth]: the same part of the page at its left edge. */
    fun afterResize(
        oldWidth: Float,
        newWidth: Float,
    ): ZoomView = if (oldWidth <= 0f) fitTo(newWidth) else copy(panX = panX * newWidth / oldWidth).fitTo(newWidth)

    private fun clampPan(
        pan: Float,
        zoom: Float,
        viewportWidth: Float,
    ): Float {
        val hidden = viewportWidth * zoom - viewportWidth
        return if (hidden < 0f) hidden / 2 else pan.coerceIn(0f, hidden)
    }
}
