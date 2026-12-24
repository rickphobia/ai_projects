package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.touch.TouchAction
import kotlin.math.abs

// A pinch that ends this near the panel's width was meant to end there. Left a hair wider, a page nobody
// can see is wider would no longer turn with a swipe.
private const val NEAR_FULL_WIDTH = 0.05f

/** Scrolls and zooms Question [number] of [pad] in its view, and keeps the place in [scrolls]. */
internal class QuestionScroll(
    private val pad: ScratchPad,
    private val number: Int,
    private val scrolls: QuestionScrolls,
) {
    private var widthPx = 0
    private var heightPx = 0
    private val place get() = scrolls[number]

    /** Called after each move. */
    var moved: () -> Unit = {}

    /** Whether the page is wider than its view, so that a finger moves it sideways too. */
    val isWide: Boolean get() = place.zoom > ZoomLimits.FILL_WIDTH

    /** Where the page is in the view: null before the view has a width and once the Question is gone. */
    val page: PagePlacement?
        get() {
            if (widthPx <= 0 || number !in pad.ids) return null
            val (topPt, leftPt, zoom) = place
            val scale = scaleAt(zoom)
            val heightPt = pad.question(number).heightPt
            return PagePlacement(QUESTION_PAGE, -leftPt * scale, -topPt * scale, scale, PAGE_WIDTH_PT, heightPt)
        }

    /** The page if the pen would write on it at [at]: below its bottom too, where it grows, but not beside it. */
    fun pageUnder(at: ScreenPoint): PagePlacement? = page?.takeIf { it.toPage(at).x in 0f..it.widthPt }

    fun resize(
        widthPx: Int,
        heightPx: Int,
    ) {
        this.widthPx = widthPx
        this.heightPx = heightPx
    }

    /** Moves [down] and [right] pixels along the page, stopping at its edges. */
    fun by(
        down: Float,
        right: Float = 0f,
    ) {
        val from = page ?: return
        show(from.view().panBy(-right, widthPx.toFloat()), down - from.top)
    }

    /** Zooms about the point between the fingers and follows them, as on a Document's page. */
    fun pinch(
        action: TouchAction.Pinch,
        zoomLocked: Boolean,
    ) {
        val from = page ?: return
        val step =
            from.view().pinch(
                Pinch(
                    focusX = action.focusX,
                    focusY = action.focusY,
                    offsetInFirstPage = -from.top,
                    zoomChange = action.zoomChange,
                    moveX = action.moveX,
                    moveY = action.moveY,
                    viewportWidth = widthPx.toFloat(),
                    zoomLocked = zoomLocked,
                ),
            )
        show(step.view, step.scrollY - from.top)
    }

    /** The fingers of a pinch have lifted. */
    fun pinchEnds() {
        if (page == null || place.zoom == ZoomLimits.FILL_WIDTH) return
        if (abs(place.zoom - ZoomLimits.FILL_WIDTH) > NEAR_FULL_WIDTH) return
        show(ZoomView(ZoomLimits.FILL_WIDTH, 0f), place.topPt * scaleAt(ZoomLimits.FILL_WIDTH))
    }

    private fun scaleAt(zoom: Float) = widthPx * zoom / PAGE_WIDTH_PT

    private fun PagePlacement.view() = ZoomView(place.zoom, -left)

    private fun show(
        view: ZoomView,
        topPx: Float,
    ) {
        val scale = scaleAt(view.zoom)
        val limit = (pad.question(number).heightPt - heightPx / scale).coerceAtLeast(0f)
        scrolls[number] = QuestionPlace((topPx / scale).coerceIn(0f, limit), view.panX / scale, view.zoom)
        moved()
    }

    private companion object {
        const val PAGE_WIDTH_PT = Paper.WIDTH_PT.toFloat()
    }
}
