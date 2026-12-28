package com.rickphobia.ricknotes.viewer

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.scratch.GoOn
import com.rickphobia.ricknotes.core.scratch.NextPause
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.scratch.hasUnsentWriting
import com.rickphobia.ricknotes.rest.Breaks

// By Document, while the app runs, so neither a turned screen nor the other Pane sends a second Next.
// Touched only on the main thread.
private val tapsByDocument = mutableMapOf<String, NextTaps>()

internal fun nextTapsOf(path: String): NextTaps = tapsByDocument.getOrPut(path) { NextTaps() }

/** The taps on one Document's Next. */
internal class NextTaps(
    private val nowMs: () -> Long = SystemClock::uptimeMillis,
) {
    private val pause = NextPause()

    /** Compose reads it to look at [isOff] again after a tap. */
    var count by mutableIntStateOf(0)
        private set

    val isOff: Boolean get() = pause.isOff(nowMs())

    fun tap(): Boolean = pause.tap(nowMs()).also { if (it) count++ }

    fun arrived() = pause.arrived()

    fun ended(sent: Boolean) = pause.ended(sent)
}

/** What Next does on the side of [panel] that shows. Notes on the page are no answer, so they are never asked about. */
internal class NextState(
    private val panel: ScratchPanelState,
    private val sender: QuestionSender,
    val taps: NextTaps,
    private val breaks: Breaks<*>? = null,
) {
    private val shown: Int? get() = panel.selected.takeIf { panel.expanded }

    val isReady: Boolean get() = panel.held != null

    /** Whether to ask first: the Question showing has writing that wasn't sent. */
    fun asksFirst(): Boolean {
        val pad = panel.held?.pad ?: return false
        return shown?.let { pad.hasUnsentWriting(it) } == true
    }

    /** Whether to ask first: there is time left of a break. */
    val isResting: Boolean get() = breaks?.isRunning == true

    /** The student is back, which the study chat hears before the Next. */
    fun endBreak() {
        breaks?.back()
    }

    fun goOn() = press(GoOn.DIRECTLY)

    fun skip() = press(GoOn.SKIPPED)

    fun sendFirst(choice: ScratchSend) = press(GoOn.SENT_FIRST, choice)

    /** Returns whether it counted: a second tap doesn't. */
    private fun press(
        how: GoOn,
        choice: ScratchSend? = null,
    ): Boolean {
        val pad = panel.held?.pad
        if (pad == null || !taps.tap()) return false
        val id = shown?.takeIf { it in pad.kept }
        if (id != null && choice != null) sender.send(pad, id, choice)
        sender.next(pad, id, how, taps::ended)
        return true
    }
}

/**
 * The ways to tell the study chat something: a Question with [sender], the student's own with [ask], and
 * [next], and with [study] that they stop or rest. [waiting] says how it went.
 */
internal class Sending(
    val sender: QuestionSender,
    val ask: AskSender,
    val next: NextState,
    val waiting: WaitingState,
    val study: StudyTaps,
    val circleAsk: CircleAsk,
) {
    /** Sends any pending Ask first, turns circling off, then settles a pending Stop. */
    fun onStopOrDispose() {
        circleAsk.settle()
        circleAsk.turnOff()
        study.stopping.settle()
    }
}
