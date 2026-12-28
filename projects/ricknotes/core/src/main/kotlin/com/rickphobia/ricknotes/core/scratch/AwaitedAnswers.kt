package com.rickphobia.ricknotes.core.scratch

import java.nio.file.Path

/**
 * The taps on the Document [pdf] that wait for an answer, in both Panes. They are kept in a file of the
 * app's own beside what was [received], since the markers don't tell whether the receiver got one, nor
 * that the student tapped its line away, and markers of another tablet are none of this one's waiting.
 * Trouble goes to [failed], each kind once, and the line still shows. Call it off the main thread.
 */
class AwaitedAnswers(
    pdf: Path,
    received: ReceivedItems,
    private val nowMs: () -> Long,
    failed: (Exception) -> Unit = {},
) : HearsReceiver {
    private val troubles = Troubles(failed)
    private val items = ItemNames(pdf, received, troubles)
    private val record = AwaitedRecord(received.waitingRecord, troubles)

    // All guarded by this object. Null until the file is read.
    private var taps: List<Awaited>? = null
    private var states = emptyMap<TapKey, TapState>()
    private var silentSinceMs: Long? = null

    /** The [taps], read from the file the first time and written to it at each change. */
    private var all: List<Awaited>
        get() =
            taps ?: record
                .load()
                // The app was stopped in between, so nobody knows how that went.
                .map { if (it.way == SendWay.SENDING) it.copy(way = SendWay.SAVED) else it }
                .also { taps = it }
        set(now) {
            if (now == taps) return
            taps = now
            record.save(now)
        }

    /** The student tapped [tap]. It takes the place of one like it that couldn't be sent, or of the last Start. */
    @Synchronized
    fun tapped(tap: Awaited) {
        val here = items.look()
        val now =
            tap.copy(
                replyBefore = tap.questionId?.let { here?.replies?.get(it) } ?: Awaited.NONE,
                itemBefore = here?.newest ?: 0,
            )
        all = all.filterNot { (it.way == SendWay.FAILED && it.isLike(tap)) || (it.isStart && tap.isStart) } + now
    }

    /** It is known now which [way] the tap [key] went. */
    @Synchronized
    fun went(
        key: TapKey,
        way: SendWay,
    ) {
        if (way == SendWay.SENT) silentSinceMs = null
        all = all.map { if (it.key == key) it.copy(way = way) else it }
    }

    @Synchronized
    fun hide(key: TapKey) {
        all = all.map { if (it.key == key) it.copy(isHidden = true) else it }
    }

    @Synchronized
    override fun coming(
        replies: Map<Int, Int>,
        sends: Map<TapKey, TapState>?,
    ) {
        all = all.notAnsweredBy(replies, sends.orEmpty())
    }

    // One the receiver doesn't name is only not known there, so what it said before still holds.
    @Synchronized
    override fun answered(sends: Map<TapKey, TapState>?) {
        silentSinceMs = null
        states = sends?.let { states + it }.orEmpty()
    }

    @Synchronized
    override fun silent() {
        silentSinceMs = silentSinceMs ?: nowMs()
        states = emptyMap()
    }

    /** Looks for answers, by the receiver or by the sync, and lets go of the taps that have theirs. */
    @Synchronized
    fun look() {
        val waiting = all.filter { nowMs() - it.timestamp < KEPT_MS }
        // The items first: a Lesson for an Ask that already counts as answered would go to a Next.
        val open = items.look()?.takeIf { waiting.isNotEmpty() }?.let(waiting::stillWaiting) ?: waiting
        states = states.filterKeys { key -> open.any { it.key == key } }
        all =
            open
                .filterNot { states[it.key] == TapState.ANSWERED || states[it.key] == TapState.PASSED }
                // Whatever the request looked like from here, the receiver has it.
                .map { if (it.key in states && it.way != SendWay.SENDING) it.copy(way = SendWay.SENT) else it }
    }

    /** What to show now, or null for nothing: the newest tap. Nothing before the first [look]. */
    @Synchronized
    fun line(): WaitingLine? {
        val shown = taps.orEmpty().filterNot { it.isHidden }
        val tap = shown.maxByOrNull { it.timestamp } ?: return null
        val now = nowMs()
        val ageMs = (now - tap.timestamp).coerceAtLeast(0)
        val says = tap.says(states[tap.key], ageMs, silentSinceMs?.let { now - it } ?: 0)
        return WaitingLine(tap.key, tap.questionId, tap.pageNumber, says, ageMs / MINUTE_MS, shown.size - 1, tap.about)
    }

    /** What is known of the Start of [timestamp], or null when it no longer waits. [look] first. */
    @Synchronized
    fun startState(timestamp: Long): TapState? {
        val start = all.firstOrNull { it.isStart && it.timestamp == timestamp } ?: return null
        return states[start.key] ?: TapState.RECEIVED
    }

    companion object {
        /** As long as the receiver tells of a tap. */
        const val KEPT_MS = 60 * 60_000L
        private const val MINUTE_MS = 60_000L
    }
}
