package com.rickphobia.ricknotes.panes

import com.rickphobia.ricknotes.core.layout.Layout
import com.rickphobia.ricknotes.core.layout.placeOf
import com.rickphobia.ricknotes.ink.InkSessions
import java.io.File

/**
 * Keeps the session, and so the undo history, of each Tab moved to the other Pane while its old place
 * closes and its new one opens. It is kept until the Tab leaves its new place, whether it ever opened
 * there or not: a slow PDF can still be opening when its Tab is closed, and a session nobody lets go
 * would refuse its Rename and Move for good.
 */
internal class MovedTabs {
    private data class NewPlace(
        val place: Int,
        val path: String,
    )

    private val kept = mutableMapOf<NewPlace, File>()

    /** The Tab of [path], showing [pdf], is about to move to the Pane at [place]. */
    fun keepFor(
        place: Int,
        path: String,
        pdf: File,
    ) {
        val to = NewPlace(place, path)
        if (to !in kept && InkSessions.handOver(pdf)) kept[to] = pdf
    }

    /**
     * Lets go of the Tabs [layout] no longer has where they moved to. A missing one too: it shows no
     * ink, and its files may come back changed.
     */
    fun keepOpenTabs(layout: Layout) {
        val open =
            layout.panes.flatMapIndexed { index, pane ->
                pane.tabs.filter { !it.missing }.map { NewPlace(layout.placeOf(index), it.path) }
            }
        letGo(kept.keys - open.toSet())
    }

    /** The Panes are gone, and every Tab with them. */
    fun letGoAll() = letGo(kept.keys.toSet())

    private fun letGo(places: Set<NewPlace>) = places.forEach { kept.remove(it)?.let(InkSessions::close) }
}
