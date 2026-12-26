package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.ink.LassoSelection
import kotlin.math.abs

private const val SAME_PLACE_PX = 0.5f

/**
 * The view of Question [number]: the asked question it answers stays in a band at the top, and the working
 * scrolls below it. Both show parts of one page, so ink has one place on it whichever band it was written in.
 * A Question that answers none has only the working.
 */
internal class QuestionBands(
    pad: ScratchPad,
    number: Int,
    scrolls: QuestionScrolls,
) {
    val asked = QuestionScroll(pad, number, scrolls.asked, QuestionPart.ASKED)
    val working = QuestionScroll(pad, number, scrolls, QuestionPart.WORKING)

    /** Called after each move of either. */
    var moved: () -> Unit = {}
        set(value) {
            field = value
            asked.moved = value
            working.moved = value
        }

    private val hasAsked get() = asked.bottomPx > 0f

    /** Whether the working goes on right where the asked question ends, so that both show as one page. */
    val joined: Boolean
        get() {
            if (!hasAsked) return true
            val above = asked.page ?: return true
            val below = working.page ?: return true
            return above.pixelsPerPoint == below.pixelsPerPoint &&
                abs(above.left - below.left) < SAME_PLACE_PX && abs(above.top - below.top) < SAME_PLACE_PX
        }

    fun resize(
        widthPx: Int,
        heightPx: Int,
    ) {
        asked.resize(widthPx, heightPx)
        working.resize(widthPx, heightPx)
    }

    /** The band at [at] in the view. */
    fun bandAt(at: ScreenPoint): QuestionScroll = if (hasAsked && at.y < asked.bottomPx) asked else working

    /** The page as the band at [at] shows it, if the pen would write on it there. */
    fun pageUnder(at: ScreenPoint): PagePlacement? = bandAt(at).pageUnder(at)

    /** The page as the band with the middle of [selection] shows it, or the working with none. */
    fun pageWith(selection: LassoSelection?): PagePlacement? {
        val isOnAsked = hasAsked && selection != null && selection.box.run { (top + bottom) / 2 } < working.fromPt
        return if (isOnAsked) asked.page else working.page
    }

    /** Whether any of [stroke] shows in [band], or in the other one where the page goes on. */
    fun shows(
        band: QuestionScroll,
        stroke: Stroke,
    ): Boolean {
        val page = band.page?.takeUnless { joined } ?: return true
        val reach = stroke.widthPt / 2
        val top = page.toPage(ScreenPoint(0f, band.topPx)).y
        val bottom = page.toPage(ScreenPoint(0f, band.bottomPx)).y
        return stroke.points.minOf { it.y } - reach < bottom && stroke.points.maxOf { it.y } + reach > top
    }

    /** [at], or the nearest point of [band]: past its edge the other band shows another part of the page. */
    fun keptIn(
        band: QuestionScroll,
        at: ScreenPoint,
    ): ScreenPoint =
        when {
            joined -> at
            band === asked -> at.copy(y = at.y.coerceAtMost(asked.bottomPx))
            else -> at.copy(y = at.y.coerceAtLeast(working.topPx))
        }
}
