package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.scratch.AwaitedAnswers
import com.rickphobia.ricknotes.core.scratch.ReceivedItems
import com.rickphobia.ricknotes.core.scratch.Waiting
import java.io.File

/** The waiting line of the Document [pdf], with its file in [folder], at the time [nowMs]. */
internal fun waitingFor(
    pdf: File,
    folder: File,
    nowMs: () -> Long,
): WaitingState {
    val received = ReceivedItems(folder.toPath(), pdf.toPath())
    return WaitingState(AwaitedAnswers(pdf.toPath(), received, nowMs) { throw AssertionError(it) }, nowMs)
}

internal val WaitingState.says: Waiting? get() = line?.says
