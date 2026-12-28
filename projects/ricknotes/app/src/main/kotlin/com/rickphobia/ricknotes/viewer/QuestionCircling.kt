package com.rickphobia.ricknotes.viewer

import android.view.MotionEvent
import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.scratch.Question
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.circleBox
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
    var ask: AskCircling<Question>? = null,
) {
    // Keeps the CircleAsk from pen-down so a state update mid-stroke finishes or cancels cleanly.
    private var started: CircleAsk? = null

    val isActive: Boolean get() = started != null

    /** Returns true when circling took over this pen-down gesture. */
    fun begin(
        at: ScreenPoint,
        band: QuestionScroll,
        clearLasso: () -> Unit,
    ): Boolean {
        val current = ask?.takeIf { it.isActive } ?: return false
        val page = band.pageUnder(at)
        if (page == null) {
            AppLog.d("pen down beside Question $number; Ask circling stays on")
        } else {
            clearLasso()
            if (current.state.down(AskTarget.Question(number), page.toPage(at))) {
                started = current.state
            }
        }
        return true
    }

    fun sample(
        event: MotionEvent,
        pointer: Int,
        band: QuestionScroll,
    ) {
        val current = started ?: return
        val target = AskTarget.Question(number)
        for (at in event.pathOf(pointer)) {
            val page = band.page ?: continue
            current.moveTo(target, page.toPage(bands.keptIn(band, at)))
        }
    }

    fun finish(
        event: MotionEvent,
        pointer: Int,
        band: QuestionScroll,
    ) {
        val current = started ?: return
        sample(event, pointer, band)
        val frozen = pad.question(number)
        current.up { _, points, liftedMs ->
            val box = circleBox(points, Paper.WIDTH_PT.toFloat(), frozen.heightPt) ?: return@up null
            ask?.takeIf { it.enabled() }?.freeze?.invoke(frozen, box, liftedMs)
        }
        started = null
    }

    fun cancel() {
        started?.cancel()
        started = null
    }

    /** Turns circling off on a clean finger tap. Returns true if it handled the tap. */
    fun fingerTap(): Boolean {
        val current = ask?.takeIf { it.isActive } ?: return false
        current.state.turnOff()
        return true
    }
}
