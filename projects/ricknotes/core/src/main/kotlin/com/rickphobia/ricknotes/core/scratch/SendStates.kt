package com.rickphobia.ricknotes.core.scratch

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement

/** What the receiver knows of a tap. */
enum class TapState {
    /** It has it, and a study chat is there that will take it. */
    RECEIVED,

    /** A study chat was told of it and still runs. */
    WORKING,

    /** No study chat will take it now. */
    NO_CHAT,
    ANSWERED,

    /** No study chat will act on it any more. */
    PASSED,
}

/** Gets what the receiver says about the taps on one Document, with each of its answers. */
interface HearsReceiver {
    /** The receiver takes the [kinds] of tap too. None from an older one. */
    fun can(kinds: Set<String>) = Unit

    /**
     * An answer is here and its items are about to be kept, with the newest of its [replies] by Question.
     * [sends] is null if the receiver doesn't tell how its Sends stand, as an older one.
     */
    fun coming(
        replies: Map<Int, Int>,
        sends: Map<TapKey, TapState>?,
    )

    /** The items of that answer are kept. */
    fun answered(sends: Map<TapKey, TapState>?)

    /** The receiver gave no answer, or none of use. */
    fun silent()

    /** Hears nothing. */
    object Nobody : HearsReceiver {
        override fun coming(
            replies: Map<Int, Int>,
            sends: Map<TapKey, TapState>?,
        ) = Unit

        override fun answered(sends: Map<TapKey, TapState>?) = Unit

        override fun silent() = Unit
    }
}

@Serializable
private data class SendStateMessage(
    val kind: String,
    val timestamp: Long,
    val state: String,
)

private val statesJson = Json { ignoreUnknownKeys = true }

/** Null when [sends] is no list. An entry that can't be read is left out: it must never hold up the items. */
internal fun decodeSendStates(sends: JsonElement?): Map<TapKey, TapState>? =
    (sends as? JsonArray)
        ?.mapNotNull { entry ->
            try {
                statesJson.decodeFromJsonElement<SendStateMessage>(entry)
            } catch (_: IllegalArgumentException) {
                null
            }
        }?.associate { TapKey(it.kind, it.timestamp) to stateOf(it.state) }

/** Anything but a list of names counts as none. */
internal fun decodeKinds(can: JsonElement?): Set<String> =
    (can as? JsonArray).orEmpty().mapNotNullTo(mutableSetOf()) { (it as? JsonPrimitive)?.contentOrNull }

// One added later is at least received.
private fun stateOf(name: String): TapState =
    TapState.entries.firstOrNull { it.name.lowercase() == name } ?: TapState.RECEIVED
