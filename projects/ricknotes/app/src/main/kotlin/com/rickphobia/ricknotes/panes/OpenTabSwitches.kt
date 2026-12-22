package com.rickphobia.ricknotes.panes

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.rickphobia.ricknotes.core.layout.Layout
import com.rickphobia.ricknotes.core.layout.placeOf
import com.rickphobia.ricknotes.viewer.TabSwitches

/**
 * The [TabSwitches] of each open Tab. Kept above the Panes, not in each Tab: turning the tablet lays
 * the Panes out anew, and a Tab's own state wouldn't find its way back. They aren't in the saved
 * Layout, so they go with their Tab.
 */
internal class OpenTabSwitches(
    private val tabs: MutableMap<String, TabSwitches> = mutableMapOf(),
) {
    // The Tabs that opened their Document on this screen: one restored with the Layout does when first selected.
    private val opened = mutableSetOf<String>()

    fun opened(
        place: Int,
        path: String,
    ) {
        opened.add(key(place, path))
    }

    fun hasOpened(
        place: Int,
        path: String,
    ): Boolean = key(place, path) in opened

    /** The switches of the Tab of [path] in the Pane at [place], all off unless switched on before. */
    fun of(
        place: Int,
        path: String,
    ): TabSwitches = tabs.getOrPut(key(place, path)) { TabSwitches() }

    /** Forgets the Tabs [layout] no longer has, so a Tab opened again starts with all off. */
    fun keepOpenTabs(layout: Layout) {
        val open = layout.panes.flatMapIndexed { index, pane -> pane.tabs.map { key(layout.placeOf(index), it.path) } }
        tabs.keys.retainAll(open.toSet())
        opened.retainAll(open.toSet())
    }

    companion object {
        /**
         * Each Tab as its key, then its switches. What an older version of the app saved, which Android
         * can hand to a newer one after an update, has another shape and is dropped.
         */
        val Saver: Saver<OpenTabSwitches, Any> =
            listSaver<OpenTabSwitches, Any>(
                save = { open -> open.tabs.flatMap { (key, switches) -> listOf(key) + switches.values() } },
                restore = { saved ->
                    val tabs = mutableMapOf<String, TabSwitches>()
                    for (tab in saved.chunked(1 + TabSwitches.COUNT)) {
                        val key = tab.first() as? String
                        val on = tab.drop(1).filterIsInstance<Boolean>()
                        if (key != null && on.size == TabSwitches.COUNT) tabs[key] = TabSwitches(on)
                    }
                    OpenTabSwitches(tabs)
                },
            )

        private fun key(
            place: Int,
            path: String,
        ) = "$place/$path"
    }
}
