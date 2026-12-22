package com.rickphobia.ricknotes.panes

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.rickphobia.ricknotes.core.layout.Layout

/**
 * Which open Tabs have their zoom locked. Kept above the Panes, not in each Tab: turning the tablet
 * lays the Panes out anew, and a Tab's own state wouldn't find its way back. It isn't in the saved
 * Layout, so a lock goes with its Tab.
 */
internal class ZoomLocks(
    lockedKeys: List<String> = emptyList(),
) {
    private val locks = lockedKeys.associateWithTo(mutableMapOf()) { mutableStateOf(true) }

    /** The lock of the Tab of [path] in [pane], open unless it was locked before. */
    fun of(
        pane: Int,
        path: String,
    ): MutableState<Boolean> = locks.getOrPut(key(pane, path)) { mutableStateOf(false) }

    /** Forgets the locks of Tabs [layout] no longer has, so a Tab opened again starts unlocked. */
    fun keepOpenTabs(layout: Layout) {
        val open = layout.panes.flatMapIndexed { pane, shown -> shown.tabs.map { key(pane, it.path) } }
        locks.keys.retainAll(open.toSet())
    }

    private fun lockedKeys(): List<String> = locks.filterValues { it.value }.keys.toList()

    companion object {
        val Saver: Saver<ZoomLocks, Any> = listSaver(save = { it.lockedKeys() }, restore = { ZoomLocks(it) })

        private fun key(
            pane: Int,
            path: String,
        ) = "$pane/$path"
    }
}
