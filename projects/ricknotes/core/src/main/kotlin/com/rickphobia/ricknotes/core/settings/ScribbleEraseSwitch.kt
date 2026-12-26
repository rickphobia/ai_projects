package com.rickphobia.ricknotes.core.settings

/** Whether scribbling over ink with a pen erases it. */
object ScribbleEraseSwitch {
    const val KEY = "scribble_erase"

    /**
     * On if never saved.
     * @throws InvalidSettingException if the stored switch is neither "true" nor "false".
     */
    fun load(source: SettingsSource): Boolean = source.readSwitch(KEY) ?: true

    fun save(
        store: SettingsStore,
        on: Boolean,
    ) {
        store.write(KEY, on.toString())
    }
}
