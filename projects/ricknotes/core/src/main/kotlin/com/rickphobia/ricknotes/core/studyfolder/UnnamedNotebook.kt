package com.rickphobia.ricknotes.core.studyfolder

import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore

/**
 * The Notebook that is made but whose name dialog hasn't been answered yet, kept in the app settings
 * as its tree path. A rotation or a killed app loses the dialog, not this, so it can be asked again.
 */
class UnnamedNotebook<S>(
    private val settings: S,
) where S : SettingsSource, S : SettingsStore {
    /** The waiting Notebook's tree path, or null when none is. Its PDF may be gone since. */
    val path: String? get() = settings.read(KEY)?.ifBlank { null }

    /** The Notebook at tree [path] was made, and waits for its name. */
    fun made(path: String) = settings.write(KEY, path)

    /** The name dialog was answered. */
    fun answered() = settings.write(KEY, "")

    companion object {
        const val KEY = "unnamed_notebook"
    }
}
