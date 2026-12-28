package com.rickphobia.ricknotes.ink

import android.view.MotionEvent
import android.view.View
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.ink.nearestPage

// Distance from the top or bottom edge where dragging a selection scrolls the pages.
internal const val EDGE_BAND_DP = 48f

// Fastest edge-scroll speed right at the edge of the view, in dp per second.
internal const val MAX_EDGE_SCROLL_DP_PER_S = 1000f

// Moving this far towards the edge arms scrolling even when grabbed inside the band.
internal const val EDGE_TRIGGER_DP = 8f

private const val NANOS_PER_SECOND = 1_000_000_000f

// Caps a stalled frame so edge scrolling never leaps past pages.
private const val MAX_FRAME_SECONDS = 0.05f

/**
 * Scroll speed (px/s) for a pen held at [yPx] in a view [viewHeightPx] tall: negative scrolls up
 * (earlier pages), positive scrolls down (later pages), faster nearer the edge, zero outside the band.
 */
internal fun edgeScrollSpeed(
    yPx: Float,
    viewHeightPx: Float,
    density: Float,
): Float {
    val band = minOf(EDGE_BAND_DP * density, viewHeightPx / 2f)
    val maxSpeed = MAX_EDGE_SCROLL_DP_PER_S * density
    return when {
        band <= 0f -> 0f
        yPx < band -> -((band - yPx) / band).coerceIn(0f, 1f) * maxSpeed
        yPx > viewHeightPx - band -> ((yPx - (viewHeightPx - band)) / band).coerceIn(0f, 1f) * maxSpeed
        else -> 0f
    }
}

/**
 * Decides when edge scrolling may begin: a selection grabbed inside the top or bottom band doesn't
 * scroll until the pen leaves that band or moves [EDGE_TRIGGER_DP] towards that edge.
 */
internal class EdgeScrollGate {
    private var startY = 0f
    private var topArmed = false
    private var bottomArmed = false

    fun start(
        yPx: Float,
        viewHeightPx: Float,
        density: Float,
    ) {
        startY = yPx
        val speed = edgeScrollSpeed(yPx, viewHeightPx, density)
        topArmed = speed >= 0f
        bottomArmed = speed <= 0f
    }

    fun speedAt(
        yPx: Float,
        viewHeightPx: Float,
        density: Float,
    ): Float {
        val speed = edgeScrollSpeed(yPx, viewHeightPx, density)
        val triggerPx = EDGE_TRIGGER_DP * density
        if (speed >= 0f || yPx <= startY - triggerPx) topArmed = true
        if (speed <= 0f || yPx >= startY + triggerPx) bottomArmed = true
        return when {
            speed < 0f && topArmed -> speed
            speed > 0f && bottomArmed -> speed
            else -> 0f
        }
    }
}

/**
 * Follows the one pen pointer working [DocumentInk.lasso]. Loops and resizes stay pinned to the page
 * they started on; moves follow the nearest page under the pen and scroll the pages while held near
 * the top or bottom edge, stopping at lift, cancel, a cleared selection or a detached view.
 */
internal class LassoTouch(
    private val ink: DocumentInk,
    private val placements: () -> List<PagePlacement>,
    private val navigation: TouchNavigation,
) {
    private var pointerId: Int? = null
    private var pinnedPage: PageId? = null
    private var lastScreen: ScreenPoint? = null
    private var scrollView: View? = null
    private val gate = EdgeScrollGate()
    private var lastFrameNs = 0L
    private var scrolling = false

    private val tick = Runnable { onFrame() }
    private val detachListener =
        object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit

            override fun onViewDetachedFromWindow(v: View) = stopScroll()
        }

    /** True while [id] is dragging or resizing a selection (so batched moves aren't needed). */
    fun isDragging(id: Int): Boolean = pointerId == id && ink.lasso.loop == null

    /** Starts a Lasso gesture on [page] at [screen] for [id]; ignores a second concurrent pointer. */
    fun start(
        view: View,
        event: MotionEvent,
        id: Int,
        page: PagePlacement,
        screen: ScreenPoint,
    ) {
        if (pointerId != null) return
        pointerId = id
        pinnedPage = page.pageId
        lastScreen = screen
        val density = view.resources.displayMetrics.density
        ink.lasso.down(page, page.toPage(screen), density)
        if (ink.lasso.loop != null) view.askUnbuffered(event)
        if (ink.lasso.isMoving) {
            attach(view)
            gate.start(screen.y, view.height.toFloat(), density)
        }
    }

    fun move(
        view: View,
        event: MotionEvent,
        id: Int,
    ) {
        if (pointerId != id) return
        movePath(view, event.pathOf(id))
    }

    fun end(
        event: MotionEvent,
        id: Int,
    ) {
        if (pointerId != id) return
        movePath(scrollView, event.pathOf(id))
        stopScroll()
        pointerId = null
        pinnedPage = null
        lastScreen = null
        ink.lasso.up()
    }

    fun cancel(id: Int) {
        if (pointerId != id) return
        stopScroll()
        pointerId = null
        pinnedPage = null
        lastScreen = null
        ink.lasso.cancel()
    }

    private fun movePath(
        view: View?,
        path: List<ScreenPoint>,
    ) {
        if (ink.lasso.isMoving) {
            val newest = path.last()
            lastScreen = newest
            nearestPage(placements(), newest)?.let { ink.lasso.moveTo(it, it.toPage(newest)) }
            if (view != null) updateScroll(view, newest)
        } else {
            val pageId = pinnedPage ?: return
            val page = placements().firstOrNull { it.pageId == pageId } ?: return
            val points = path.map(page::toPage)
            ink.lasso.moveTo(page, points.last(), passed = points.dropLast(1))
        }
    }

    private fun updateScroll(
        view: View,
        screen: ScreenPoint,
    ) {
        val speed = gate.speedAt(screen.y, view.height.toFloat(), view.resources.displayMetrics.density)
        if (speed == 0f || !view.isAttachedToWindow) {
            stopScroll()
            return
        }
        attach(view)
        if (!scrolling) {
            scrolling = true
            lastFrameNs = System.nanoTime()
            view.postOnAnimation(tick)
        }
    }

    private fun onFrame() {
        scrolling = false
        val view = scrollView
        val screen = lastScreen
        if (view == null || screen == null) {
            stopScroll()
            return
        }
        val active = pointerId != null && view.isAttachedToWindow && ink.lasso.isMoving && ink.lasso.selection != null
        val speed =
            if (active) gate.speedAt(screen.y, view.height.toFloat(), view.resources.displayMetrics.density) else 0f
        if (speed == 0f) {
            stopScroll()
        } else {
            val nowNs = System.nanoTime()
            if (lastFrameNs != 0L) {
                val dt = ((nowNs - lastFrameNs) / NANOS_PER_SECOND).coerceAtMost(MAX_FRAME_SECONDS)
                navigation.nudge(speed * dt)
                nearestPage(placements(), screen)?.let { ink.lasso.moveTo(it, it.toPage(screen)) }
            }
            lastFrameNs = nowNs
            scrolling = true
            view.postOnAnimation(tick)
        }
    }

    private fun attach(view: View) {
        if (scrollView === view) return
        scrollView?.removeOnAttachStateChangeListener(detachListener)
        scrollView = view
        view.addOnAttachStateChangeListener(detachListener)
    }

    private fun stopScroll() {
        scrollView?.removeCallbacks(tick)
        scrolling = false
        lastFrameNs = 0L
    }
}
