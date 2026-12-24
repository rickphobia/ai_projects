package com.rickphobia.ricknotes.viewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.start.LocalStart

/**
 * The Tab a Start opened its Notebook in, until that Tab shows the AI panel with the page beside it. Kept
 * while the app runs, as the Tab may still have to open. Touched only on the main thread.
 */
internal object StudyTurn {
    private var waiting by mutableStateOf<Pair<Int, String>?>(null)

    /** The Tab of the Document at tree path [path] in the Pane at place [pane] is to turn. */
    fun to(
        pane: Int,
        path: String,
    ) {
        waiting = pane to path
    }

    fun isFor(tab: DocumentTab): Boolean = waiting == tab.pane to tab.pdf.treePath

    fun done() {
        waiting = null
    }
}

/** Turns the [tab] on the screen to Learning when a Start opened it, and notes a Notebook used so. */
@Composable
internal fun StudySide(
    tab: DocumentTab,
    ink: DocumentInk,
    panel: ScratchPanelState,
) {
    val turns = StudyTurn.isFor(tab)
    LaunchedEffect(turns) {
        if (!turns) return@LaunchedEffect
        StudyTurn.done()
        panel.fold()
        if (!panel.aiOpen) panel.toggleAi()
        // The student waits for what comes, as after a Send.
        tab.turns.sent()
    }
    val used = LocalStart.current.used
    val studies = panel.aiOpen && ink.notebook != null
    LaunchedEffect(studies) { if (studies) used(tab.pdf.treePath) }
}
