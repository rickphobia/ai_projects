package com.rickphobia.ricknotes.start

import androidx.compose.runtime.staticCompositionLocalOf
import com.rickphobia.ricknotes.logging.AppLog

/**
 * [start] asks what to start with. [used] notes that the Notebook at a tree path shows with the AI panel
 * on: the next Start for its course opens it.
 */
internal class StartActions(
    val start: () -> Unit,
    val used: (notebook: String) -> Unit,
)

/** Home and both Panes share one. Elsewhere it only logs. */
internal val LocalStart =
    staticCompositionLocalOf { StartActions({ AppLog.w("Start used outside home and the Document screen") }, {}) }
