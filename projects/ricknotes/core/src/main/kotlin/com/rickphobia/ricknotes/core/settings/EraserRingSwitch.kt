package com.rickphobia.ricknotes.core.settings

/** Whether a ring shows how far the hovering Eraser reaches. */
object EraserRingSwitch {
    // Named for the dot every pen had until ticket 120, so a switch turned off before stays off.
    const val KEY = "hover_dot"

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

/** The on/off switch stored under [key], or null if it was never saved. */
internal fun SettingsSource.readSwitch(key: String): Boolean? {
    val value = read(key) ?: return null
    return value.toBooleanStrictOrNull() ?: throw InvalidSettingException(key, value, "is neither true nor false")
}
