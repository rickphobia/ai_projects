package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.REST
import com.rickphobia.ricknotes.core.scratch.STOP
import com.rickphobia.ricknotes.rest.Breaks
import com.rickphobia.ricknotes.rest.ReceiverKinds

/** The Document at tree path [document], the PDF at [pdf]. [hasReceiver]: there is an address to send to. */
internal class StudyPlace(
    val document: String,
    val pdf: String,
    val hasReceiver: Boolean,
)

/**
 * What Stop, Rest and "I'm back" do on the Document of [panel], which is at [place]. [tell] shows a
 * string to the student.
 */
internal class StudyTaps(
    private val place: StudyPlace,
    private val panel: ScratchPanelState,
    private val sender: QuestionSender,
    val stopping: StopState,
    val breaks: Breaks<*>,
    private val tell: (Int) -> Unit,
    private val settleAsk: () -> Unit = {},
) {
    val isReady: Boolean get() = panel.held != null

    /**
     * Stops once Undo is over, with the Question that shows now. An older receiver would take unfinished
     * writing for a finished answer, so without its word nothing is sent at all.
     */
    fun stop() {
        val pad = panel.held?.pad ?: return
        val problem = problem(STOP, R.string.stop_unknown, R.string.stop_no_answer, R.string.stop_no_receiver)
        if (problem != null) return tell(problem)
        settleAsk()
        val id = panel.selected.takeIf { panel.expanded }
        stopping.tap { sender.stop(pad, id?.takeIf { it in pad.kept }) }
    }

    /** Begins a break. It counts and rings whether or not the study chat can be told. */
    fun rest(minutes: Int) {
        // Settle before beginning the new break so the Ask's tap hook doesn't end it right away.
        settleAsk()
        breaks.begin(place.document, place.pdf, minutes)
        problem(REST, R.string.rest_unknown, R.string.rest_no_answer, null)?.let(tell)
    }

    private fun problem(
        kind: String,
        unknown: Int,
        noAnswer: Int,
        noReceiver: Int?,
    ): Int? {
        val kinds = ReceiverKinds.known
        return when {
            !place.hasReceiver -> noReceiver
            kinds == null -> noAnswer
            kind !in kinds -> unknown
            else -> null
        }
    }
}
