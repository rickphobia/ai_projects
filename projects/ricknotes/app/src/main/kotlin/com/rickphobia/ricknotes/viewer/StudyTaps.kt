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

/** The [stopping] Undo state, the [breaks] timer, and [settleAsk] to send a pending Ask first. */
internal class StudyState(
    val stopping: StopState,
    val breaks: Breaks<*>,
    val settleAsk: () -> Unit = {},
)

/**
 * What Stop, Rest and "I'm back" do on the Document of [panel], which is at [place]. [tell] shows a
 * string to the student.
 */
internal class StudyTaps(
    private val place: StudyPlace,
    private val panel: ScratchPanelState,
    private val sender: QuestionSender,
    private val state: StudyState,
    internal val tell: (Int) -> Unit,
) {
    val stopping: StopState get() = state.stopping
    val breaks: Breaks<*> get() = state.breaks
    val isReady: Boolean get() = panel.held != null
    val hasReceiver: Boolean get() = place.hasReceiver

    /**
     * Stops once Undo is over, with the Question that shows now. An older receiver would take unfinished
     * writing for a finished answer, so without its word nothing is sent at all.
     */
    fun stop() {
        val pad = panel.held?.pad ?: return
        val problem =
            receiverProblem(
                place.hasReceiver,
                STOP,
                R.string.stop_unknown,
                R.string.stop_no_answer,
                R.string.stop_no_receiver,
            )
        if (problem != null) return tell(problem)
        state.settleAsk()
        val id = panel.selected.takeIf { panel.expanded }
        stopping.tap { sender.stop(pad, id?.takeIf { it in pad.kept }) }
    }

    /** Begins a break. It counts and rings whether or not the study chat can be told. */
    fun rest(minutes: Int) {
        // Settle before beginning the new break so the Ask's tap hook doesn't end it right away.
        state.settleAsk()
        breaks.begin(place.document, place.pdf, minutes)
        receiverProblem(place.hasReceiver, REST, R.string.rest_unknown, R.string.rest_no_answer, null)?.let(tell)
    }
}

/**
 * Checks whether the receiver accepts [kind], returning the message to show when it doesn't, or
 * null when it does.
 */
internal fun receiverProblem(
    hasReceiver: Boolean,
    kind: String,
    unknown: Int,
    noAnswer: Int,
    noReceiver: Int?,
): Int? {
    val kinds = ReceiverKinds.known
    return when {
        !hasReceiver -> noReceiver
        kinds == null -> noAnswer
        kind !in kinds -> unknown
        else -> null
    }
}
