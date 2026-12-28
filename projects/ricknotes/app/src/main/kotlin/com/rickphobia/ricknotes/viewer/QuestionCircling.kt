package com.rickphobia.ricknotes.viewer

import android.view.MotionEvent
import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.scratch.Question
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.circleBox
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.ink.pathOf
import com.rickphobia.ricknotes.logging.AppLog

/**
 * Handles pen circling for Ask on Question [number], keeping QuestionView free of Ask's loop rules.
 * Circling writes no ink, selects nothing, and works on a blank Question.
 */
internal class QuestionCircling(
    private val pad: ScratchPad,
    private val number: Int,
    private val bands: QuestionBands,
    private val circleAsk: CircleAsk?,
) {
    var onCircle: ((Question, PageRect, Long) -> (() -> Unit)?)? = null
    private var active = false

    val isActive: Boolean get() = active

    /** Returns true when circling took over this pen-down gesture. */
    fun begin(
        at: ScreenPoint,
        band: QuestionScroll,
        clearLasso: () -> Unit,
    ): Boolean {
        val ask = circleAsk?.takeIf { it.isActive } ?: return false
        val page = band.pageUnder(at)
        if (page == null) {
            AppLog.d("pen down beside Question $number; Ask circling stays on")
            return true
        }
        clearLasso()
        active = ask.down(AskTarget.Question(number), page.toPage(at))
        return true
    }

    fun sample(
        event: MotionEvent,
        pointer: Int,
        band: QuestionScroll,
    ) {
        if (!active) return
        val target = AskTarget.Question(number)
        for (at in event.pathOf(pointer)) {
            val page = band.page ?: continue
            circleAsk?.moveTo(target, page.toPage(bands.keptIn(band, at)))
        }
    }

    fun finish(
        event: MotionEvent,
        pointer: Int,
        band: QuestionScroll,
    ) {
        if (!active) return
        sample(event, pointer, band)
        val frozen = pad.question(number)
        circleAsk?.up { _, points, liftedMs ->
            val box = circleBox(points, Paper.WIDTH_PT.toFloat(), frozen.heightPt) ?: return@up null
            onCircle?.invoke(frozen, box, liftedMs)
        }
        active = false
    }

    fun cancel() {
        if (!active) return
        circleAsk?.cancel()
        active = false
    }

    /** Turns circling off on a clean finger tap. Returns true if it handled the tap. */
    fun fingerTap(): Boolean {
        val ask = circleAsk?.takeIf { it.isActive } ?: return false
        ask.turnOff()
        return true
    }
}
