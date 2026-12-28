package com.rickphobia.deskwidget

import kotlinx.serialization.Serializable

const val UNDO_FOR = 5_000L

/**
 * A change on its way to the desk. [sent] is written down before it leaves, so that it leaves once. [unsure] when its
 * result can't be known any more: its guess isn't shown, and the desk is read again. [sendAt] delays sending so the
 * owner can undo; an app stopped during that window marks [cancelled] and sends nothing.
 */
@Serializable
data class Pending(
    val number: Int,
    val change: Change,
    val sent: Boolean = false,
    val unsure: Boolean = false,
    val sendAt: Long? = null,
    val cancelled: Boolean = false,
    val label: String? = null,
) {
    /** True while a delayed change is still waiting in its Undo window. */
    val waiting: Boolean get() = sendAt != null && !sent && !unsure && !cancelled
}

/** Kept in a file of its own, apart from what the desk answered. */
@Serializable
data class Guesses(
    val pending: Pending? = null,
    val presses: Map<String, String> = emptyMap(),
    val count: Int = 0,
) {
    /** The change whose guess is shown just now. */
    val shown: Change? get() = pending?.takeUnless { it.unsure || it.cancelled }?.change

    /** Null while another change is on its way. A refill gets the ID of its press: the last one, if still open. */
    fun start(
        change: Change,
        id: () -> String = ::randomId,
        sendAt: Long? = null,
        label: String? = null,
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
                copy(pending = Pending(number, change, sendAt = sendAt, label = label), count = number)
            }
        }
    }

    /** Milliseconds remaining before a delayed change may leave. */
    fun waitMs(now: Long): Long {
        val target = pending?.takeIf { it.waiting }?.sendAt ?: return 0L
        return (target - now).coerceAtLeast(0L)
    }

    /** Null when it may have been sent before, was cancelled, or its Undo window is still open. */
    fun sending(now: Long = Long.MAX_VALUE): Guesses? {
        val item = pending ?: return null
        val blocked = item.sent || item.unsure || item.cancelled
        val tooEarly = item.sendAt != null && now < item.sendAt
        return if (blocked || tooEarly) null else copy(pending = item.copy(sent = true))
    }

    /** Cancels a delayed change while it has not yet been marked as sent. */
    fun undo(number: Int): Guesses? =
        pending
            ?.takeIf { it.number == number && it.waiting }
            ?.let { copy(pending = null) }

    /** Also what a new process makes of the file an earlier one left behind. */
    fun unsure(): Guesses {
        val item = pending ?: return this
        val stoppedBeforeSend = !item.sent && item.sendAt != null
        return copy(pending = item.copy(unsure = true, cancelled = item.cancelled || stoppedBeforeSend))
    }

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
