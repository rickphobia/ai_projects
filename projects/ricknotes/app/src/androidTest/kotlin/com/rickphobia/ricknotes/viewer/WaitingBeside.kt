package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.scratch.AwaitedAnswers
import com.rickphobia.ricknotes.core.scratch.ReceivedItems
import java.io.File

/** The waiting line of the Document [pdf], with its file beside it and not in the app's own storage. */
internal fun waitingBeside(
    pdf: File,
    nowMs: () -> Long = System::currentTimeMillis,
): WaitingState {
    val received = ReceivedItems(File(pdf.parentFile, "private").toPath(), pdf.toPath())
    return WaitingState(AwaitedAnswers(pdf.toPath(), received, nowMs))
}
