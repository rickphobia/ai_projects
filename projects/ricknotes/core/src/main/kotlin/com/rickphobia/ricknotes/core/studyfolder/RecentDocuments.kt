package com.rickphobia.ricknotes.core.studyfolder

import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore

/**
 * The last [LIMIT] Documents opened, newest first, kept in the app settings as tree paths
 * (relative to the Study folder) one per line. Paths are relative so a renamed Study folder
 * doesn't leave them pointing at the old place. Another list of the kind has its own [key] and [limit].
 */
class RecentDocuments<S>(
    private val settings: S,
    private val key: String = KEY,
    private val limit: Int = LIMIT,
) where S : SettingsSource, S : SettingsStore {
    /** The stored paths. A missing or messy stored list is read leniently: it only costs the Recent row. */
    fun paths(): List<String> =
        settings
            .read(key)
            .orEmpty()
            .lines()
            .filter { it.isNotBlank() }
            .distinct()
            .take(limit)

    /** Records that the Document at tree [path] was opened. */
    fun opened(path: String) {
        val updated = (listOf(path) + paths().filter { it != path }).take(limit)
        settings.write(key, updated.joinToString("\n"))
    }

    /** The Document at [from], or the Documents inside the folder at [from], now live at [to]; their order stays. */
    fun renamed(
        from: String,
        to: String,
    ) {
        val stored = paths()
        val updated = stored.map { renamedPath(it, from, to) ?: it }
        if (updated != stored) settings.write(key, updated.joinToString("\n"))
    }

    companion object {
        const val KEY = "recent_documents"
        const val LIMIT = 8
    }
}
