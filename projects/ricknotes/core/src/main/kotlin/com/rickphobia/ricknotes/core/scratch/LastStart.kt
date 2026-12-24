package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The last Start the receiver has: when it was tapped, for which Course folder, and its Notebook's tree path. */
@Serializable
data class LastStart(
    val document: String,
    val course: String,
    val timestamp: Long,
) {
    /**
     * Whether a Start for [course] at [nowMs] asks first, as this one is still on its way in [state], null
     * when it no longer waits. A chat at work on it doesn't mind one of another course.
     */
    fun asksFirst(
        course: String,
        nowMs: Long,
        state: TapState?,
    ): Boolean =
        nowMs - timestamp in 0 until ON_ITS_WAY_MS &&
            when (state) {
                TapState.RECEIVED -> true
                TapState.WORKING -> course == this.course
                else -> false
            }

    companion object {
        /** After this long without an answer the line says so, and tapping Start again is right. */
        const val ON_ITS_WAY_MS = 10 * 60_000L
        private const val KEY = "last_start"

        /** Null when there is none, or it can't be read. */
        fun load(source: SettingsSource): LastStart? =
            try {
                source.read(KEY)?.let { Json.decodeFromString<LastStart>(it) }
            } catch (_: SerializationException) {
                null
            }

        fun save(
            store: SettingsStore,
            start: LastStart,
        ) = store.write(KEY, Json.encodeToString(start))
    }
}
