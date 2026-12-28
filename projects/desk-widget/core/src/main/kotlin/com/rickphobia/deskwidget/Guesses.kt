package com.rickphobia.deskwidget

import kotlinx.serialization.Serializable

/**
 * A change on its way to the desk. [sent] is written down before it leaves, so that it leaves once. [unsure] when its
 * result can't be known any more: its guess isn't shown, and the desk is read again.
 */
@Serializable
data class Pending(
    val number: Int,
    val change: Change,
    val sent: Boolean = false,
    val unsure: Boolean = false,
)

/** Kept in a file of its own, apart from what the desk answered. */
@Serializable
data class Guesses(
    val pending: Pending? = null,
    val presses: Map<String, String> = emptyMap(),
    val count: Int = 0,
) {
    /** The change whose guess is shown just now. */
    val shown: Change? get() = pending?.takeUnless { it.unsure }?.change

    /** Null while another change is on its way. A refill gets the ID of its press: the last one, if still open. */
    fun start(
        change: Change,
        id: () -> String = ::randomId,
    ): Guesses? {
        val number = count + 1
        return when {
            pending != null -> {
                null
            }

            change is Change.Reset -> {
                val press = presses[change.account] ?: id()
                Guesses(Pending(number, change.copy(press = press)), presses + (change.account to press), number)
            }

            else -> {
                copy(pending = Pending(number, change), count = number)
            }
        }
    }

    /** Null when it may have been sent before: then it must not be sent again. */
    fun sending(): Guesses? = pending?.takeUnless { it.sent || it.unsure }?.let { copy(pending = it.copy(sent = true)) }

    /** Also what a new process makes of the file an earlier one left behind. */
    fun unsure(): Guesses = copy(pending = pending?.copy(unsure = true))

    /** [settled]: the desk gave a clear answer, so the next press of a refill is a new one. */
    fun ended(settled: Boolean): Guesses {
        val account = (pending?.change as? Change.Reset)?.account
        return copy(pending = null, presses = if (settled && account != null) presses - account else presses)
    }
}

private const val SURE_FOR = 5_000L

/** The two taps of what stops chats or uses something up. Times are in milliseconds of a clock that never jumps. */
data class Sure(
    private val change: Change? = null,
    private val until: Long = 0,
) {
    fun armed(
        change: Change,
        now: Long,
    ): Boolean = this.change == change && now < until

    /** The state after a tap on [change], and whether that tap sends it. */
    fun tap(
        change: Change,
        now: Long,
    ): Pair<Sure, Boolean> =
        when {
            !change.sure || armed(change, now) -> Sure() to true
            else -> Sure(change, now + SURE_FOR) to false
        }

    /** Milliseconds until the first tap is forgotten. */
    fun left(now: Long): Long = if (change == null) 0 else (until - now).coerceAtLeast(0)
}
