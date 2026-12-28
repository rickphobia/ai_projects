package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.touch.FingerGestures
import com.rickphobia.ricknotes.viewer.AskCircling

/** What the pen and fingers do on the pages: [penMode], [gestures], and optional [ask] circling. */
internal class InkInput(
    val penMode: () -> PenMode,
    val gestures: FingerGestures,
    val ask: AskCircling<PageId>? = null,
)
