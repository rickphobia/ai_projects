package com.rickphobia.ricknotes.panes

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.rickphobia.ricknotes.core.layout.Layout
import com.rickphobia.ricknotes.viewer.TabSwitches

/**
 * The [TabSwitches] of each open Tab. Kept above the Panes, not in each Tab: turning the tablet lays
 * the Panes out anew, and a Tab's own state wouldn't find its way back. They aren't in the saved
 * Layout, so they go with their Tab.
 */
internal class OpenTabSwitches(
    private val tabs: MutableMap<String, TabSwitches> = mutableMapOf(),
) {
    /** The switches of the Tab of [path] in [pane], all off unless switched on before. */
    fun of(
        pane: Int,
        path: String,
    ): TabSwitches = tabs.getOrPut(key(pane, path)) { TabSwitches() }

    /** Forgets the Tabs [layout] no longer has, so a Tab opened again starts with all off. */
    fun keepOpenTabs(layout: Layout) {
        val open = layout.panes.flatMapIndexed { pane, shown -> shown.tabs.map { key(pane, it.path) } }
        tabs.keys.retainAll(open.toSet())
    }

    companion object {
        /** Each Tab as its key, then its switches. */
        val Saver: Saver<OpenTabSwitches, Any> =
            listSaver<OpenTabSwitches, Any>(
                save = { open -> open.tabs.flatMap { (key, switches) -> listOf(key) + switches.values() } },
                restore = { saved ->
                    val tabs =
                        saved.chunked(1 + TabSwitches.COUNT).associate { tab ->
                            tab.first() as String to TabSwitches(tab.drop(1).map { it as Boolean })
                        }
                    OpenTabSwitches(tabs.toMutableMap())
                },
            )

        private fun key(
            pane: Int,
            path: String,
        ) = "$pane/$path"
    }
}
