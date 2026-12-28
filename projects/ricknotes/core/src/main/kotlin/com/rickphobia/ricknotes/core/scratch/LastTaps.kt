package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.PageId

/** One tap that sends something: [choice] on a [question], or an Ask about the Document's page [pageId]. */
internal class Tap(
    val question: Question?,
    val pageId: PageId?,
    val choice: ScratchSend,
    val tappedMs: Long,
    val timestamp: Long,
    val circled: Boolean = false,
) {
    var failed = false

    fun isDoubleTap(next: Tap): Boolean =
        // Two circles within a second are two separate Asks, never a double tap.
        !circled && !next.circled && !failed &&
            next.question === question && next.pageId == pageId && next.choice == choice &&
            next.tappedMs - tappedMs in 0 until ScratchPad.DOUBLE_TAP_MS
}

/** The last taps of one pad, and the timestamps they got. Its owner guards it. */
internal class LastTaps {
    /** An Ask is kept apart: it is no answer, so it never stands in for one. */
    var answer: Tap? = null
        private set
    private var ask: Tap? = null

    /** The last answer and the last Ask, the newest first. */
    val latest: List<Tap> get() = listOfNotNull(answer, ask).sortedByDescending { it.timestamp }
    private var timestamp = -1L

    /** A new timestamp for [nowMs]. It names the marker, so two in one millisecond need two. */
    fun timestamp(nowMs: Long): Long = maxOf(nowMs, timestamp + 1).also { timestamp = it }

    /** The tap to send, or null for a double tap. */
    fun tap(
        question: Question?,
        pageId: PageId?,
        choice: ScratchSend,
        nowMs: Long,
        circled: Boolean = false,
    ): Tap? {
        val isAsk = choice == ScratchSend.ASK
        val tap = Tap(question, pageId, choice, nowMs, maxOf(nowMs, timestamp + 1), circled)
        if ((if (isAsk) ask else answer)?.isDoubleTap(tap) == true) return null
        if (isAsk) ask = tap else answer = tap
        timestamp = tap.timestamp
        return tap
    }
}
