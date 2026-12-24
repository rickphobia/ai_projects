package com.rickphobia.ricknotes.start

import androidx.compose.runtime.staticCompositionLocalOf
import com.rickphobia.ricknotes.core.studyfolder.TreeNode
import com.rickphobia.ricknotes.logging.AppLog

/**
 * [start] asks what to start with. [used] notes that the Notebook at a tree path shows with the AI panel
 * on: the next Start for its course opens it. [queue] gives what puts a folder or PDF of the tree in the
 * student's queue, or null where that can't be done.
 */
internal class StartActions(
    val start: () -> Unit,
    val used: (notebook: String) -> Unit,
    val queue: (TreeNode) -> (() -> Unit)? = { null },
)

/** Home and both Panes share one. Elsewhere it only logs. */
internal val LocalStart =
    staticCompositionLocalOf { StartActions({ AppLog.w("Start used outside home and the Document screen") }, {}) }
