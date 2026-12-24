package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * A break from studying, begun at [timestamp] on the Document at tree path [document], the PDF at [pdf].
 * It is kept by its times and never counted down, so it goes on while the app is closed or the tablet off.
 */
@Serializable
data class Rest(
    val document: String,
    val pdf: String,
    val timestamp: Long,
    val minutes: Int,
    /** The study chat is told of it, so it is to hear of its end too. */
    val isTold: Boolean = false,
    /** Its end was rung for, or came while nothing could ring. */
    val hasRung: Boolean = false,
) {
    val endMs: Long get() = timestamp + lengthMs
    private val lengthMs: Long get() = minutes * MINUTE_MS

    /** What is left at [nowMs]. Never more than the whole break, also when the clock was put back. */
    fun leftMs(nowMs: Long): Long = (endMs - nowMs).coerceIn(0, lengthMs)

    fun isOver(nowMs: Long): Boolean = nowMs >= endMs

    /** Whether it still rings at [nowMs], when the tablet was off or locked at its end. */
    fun ringsLate(nowMs: Long): Boolean = !hasRung && nowMs <= endMs + LATE_MS

    companion object {
        /** The lengths to pick from, in minutes. */
        val CHOICES = listOf(5, 15, 25)

        /** The bell stops by itself after this long. */
        const val RING_MS = 60_000L
        private const val MINUTE_MS = 60_000L
        const val LATE_MS = 10 * MINUTE_MS
        private const val KEY = "rest"

        /** Null when there is none, or it can't be read. */
        fun load(source: SettingsSource): Rest? =
            try {
                source.read(KEY)?.takeIf { it.isNotEmpty() }?.let { Json.decodeFromString<Rest>(it) }
            } catch (_: SerializationException) {
                null
            }

        /** Null: there is no break any more. */
        fun save(
            store: SettingsStore,
            rest: Rest?,
        ) = store.write(KEY, rest?.let { Json.encodeToString(it) }.orEmpty())
    }
}
