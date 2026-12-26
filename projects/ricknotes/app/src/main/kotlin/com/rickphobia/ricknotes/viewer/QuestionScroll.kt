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

/** How much of the view's height an asked question gets at most. A longer one scrolls in it. */
internal const val ASKED_SHARE = 0.4f

/** The part of a Question that a band of its view shows. */
internal enum class QuestionPart { ASKED, WORKING }

/**
 * Scrolls and zooms one [part] of Question [number] of [pad] in its band of the view, and keeps the place in
 * [scrolls]. The working has the whole view when the Question answers no asked question.
 */
internal class QuestionScroll(
    private val pad: ScratchPad,
    private val number: Int,
    private val scrolls: QuestionScrolls,
    private val part: QuestionPart = QuestionPart.WORKING,
) {
    private var widthPx = 0
    private var heightPx = 0
    private val place get() = scrolls[number]
    private val isAsked get() = part == QuestionPart.ASKED

    /** How far down the page the asked question reaches. */
    private val headPt: Float
        get() = if (number in pad.ids) pad.question(number).asked?.headPt ?: 0f else 0f

    // As it shows at the view's width, so zooming it leaves the working where it is.
    private val headPx get() = minOf(headPt * scaleAt(ZoomLimits.FILL_WIDTH), heightPx * ASKED_SHARE)

    /** Where the band begins and ends in the view. */
    val topPx: Float get() = if (isAsked) 0f else headPx
    val bottomPx: Float get() = if (isAsked) headPx else heightPx.toFloat()

    /** Where on the page the part begins and ends. */
    val fromPt: Float get() = if (isAsked) 0f else headPt
    val toPt: Float get() = if (isAsked) headPt else pad.question(number).heightPt

    // A place kept from before may be above the working, or below the end of an asked question.
    private val topPt: Float
        get() {
            val end = if (isAsked) lastTopPt(scaleAt(place.zoom)) else Float.MAX_VALUE
            return place.topPt.coerceIn(fromPt, end)
        }

    /** Called after each move. */
    var moved: () -> Unit = {}

    /** Whether the page is wider than its view, so that a finger moves it sideways too. */
    val isWide: Boolean get() = place.zoom > ZoomLimits.FILL_WIDTH

    /** Where the page is in the view: null before the view has a width and once the Question is gone. */
    val page: PagePlacement?
        get() {
            if (widthPx <= 0 || number !in pad.ids) return null
            val scale = scaleAt(place.zoom)
            val heightPt = pad.question(number).heightPt
            val top = topPx - topPt * scale
            return PagePlacement(QUESTION_PAGE, -place.leftPt * scale, top, scale, PAGE_WIDTH_PT, heightPt)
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

    /** Moves [down] and [right] pixels along the page, stopping at its part's edges. */
    fun by(
        down: Float,
        right: Float = 0f,
    ) {
        val from = page ?: return
        show(from.view().panBy(-right, widthPx.toFloat()), down + from.hiddenPx)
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
                    focusY = action.focusY - topPx,
                    offsetInFirstPage = from.hiddenPx,
                    // An asked question gets no narrower than the view, so its place mustn't move as if it did.
                    zoomChange = action.zoomChange.coerceAtLeast(if (isAsked) FULL_WIDTH.zoom / place.zoom else 0f),
                    moveX = action.moveX,
                    moveY = action.moveY,
                    viewportWidth = widthPx.toFloat(),
                    zoomLocked = zoomLocked,
                ),
            )
        show(step.view.takeIf { !isAsked || it.zoom > FULL_WIDTH.zoom } ?: FULL_WIDTH, step.scrollY + from.hiddenPx)
    }

    /** The fingers of a pinch have lifted. */
    fun pinchEnds() {
        if (page == null || place.zoom == ZoomLimits.FILL_WIDTH) return
        if (abs(place.zoom - ZoomLimits.FILL_WIDTH) > NEAR_FULL_WIDTH) return
        show(FULL_WIDTH, topPt * scaleAt(ZoomLimits.FILL_WIDTH))
    }

    private fun scaleAt(zoom: Float) = widthPx * zoom / PAGE_WIDTH_PT

    /** The highest point of the page the band can have at its top with nothing left to scroll to. */
    private fun lastTopPt(scale: Float) = (toPt - (bottomPx - topPx) / scale).coerceAtLeast(fromPt)

    /** How much of the page is above the band. */
    private val PagePlacement.hiddenPx get() = topPx - top

    private fun PagePlacement.view() = ZoomView(place.zoom, -left)

    private fun show(
        view: ZoomView,
        hiddenPx: Float,
    ) {
        val scale = scaleAt(view.zoom)
        val topPt = (hiddenPx / scale).coerceIn(fromPt, lastTopPt(scale))
        scrolls[number] = QuestionPlace(topPt, view.panX / scale, view.zoom)
        moved()
    }

    private companion object {
        const val PAGE_WIDTH_PT = Paper.WIDTH_PT.toFloat()
        val FULL_WIDTH = ZoomView(ZoomLimits.FILL_WIDTH, 0f)
    }
}
