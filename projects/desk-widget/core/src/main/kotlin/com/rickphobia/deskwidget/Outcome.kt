package com.rickphobia.deskwidget

import kotlinx.serialization.SerializationException

/**
 * What came back. [words] are the desk's own reason. [clear] is false when it can't be told whether the desk had the
 * request: no answer at all, or one that isn't the door's.
 */
data class Reply(
    val answer: Answer? = null,
    val error: Failure? = null,
    val words: String? = null,
    val clear: Boolean = true,
    val status: Int? = null,
)

private const val OK = 200

/** Reads a response. A body that isn't the door's JSON is still told by its status code. */
fun reply(
    status: Int,
    text: String,
    now: Long,
): Reply {
    val envelope =
        try {
            json.decodeFromString<Envelope>(text)
        } catch (_: SerializationException) {
            null
        }
    val error = if (status == OK) Failure.UNCLEAR else failure(status, envelope?.time, now)
    return when {
        envelope == null -> Reply(error = error, clear = false, status = status)
        status == OK && envelope.answer != null -> Reply(envelope.answer, status = status)
        else -> Reply(error = error, words = envelope.error?.takeIf(String::isNotBlank), status = status)
    }
}

sealed interface Outcome {
    data class Done(
        val answer: Answer,
    ) : Outcome

    /** Nothing was changed. [settled]: the desk itself decided, so the next press is a new one. */
    data class Back(
        val words: String,
        val settled: Boolean,
    ) : Outcome

    /** It may have been changed: read again, and never send it again by itself. */
    data class Unknown(
        val words: String,
    ) : Outcome
}

// For these the door sends only "refused" or "too many"; the app's words say what to do.
private val bare = setOf(Failure.REFUSED, Failure.CLOCK, Failure.LIMIT)

fun outcome(reply: Reply): Outcome {
    val error = reply.error ?: Failure.UNCLEAR
    val words = reply.words?.takeUnless { error in bare } ?: error.words
    return when {
        reply.answer != null -> Outcome.Done(reply.answer)
        !reply.clear || error == Failure.UNCLEAR || error == Failure.NETWORK -> Outcome.Unknown(words)
        error == Failure.AWAY -> Outcome.Back(again(words), settled = false)
        else -> Outcome.Back(words, settled = error == Failure.VALUE)
    }
}

private fun again(words: String): String =
    if (words.contains("try again", ignoreCase = true)) words else "${words.trimEnd('.')}. Try again."
