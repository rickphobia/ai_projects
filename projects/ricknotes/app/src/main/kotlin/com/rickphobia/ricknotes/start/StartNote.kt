package com.rickphobia.ricknotes.start

import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.KeptStarts
import com.rickphobia.ricknotes.core.scratch.LastStart
import com.rickphobia.ricknotes.core.scratch.QueueAnswer
import com.rickphobia.ricknotes.core.scratch.StartsAnswer
import com.rickphobia.ricknotes.core.scratch.TapState

/** A line in the window or note: the string [words], with the time [atMs] or [name] in it if it has one. */
internal data class StartNote(
    val words: Int,
    val atMs: Long? = null,
    val name: String? = null,
)

/** The last Start the receiver has, and how it stands: null once it no longer waits. */
internal class SentStart(
    val start: LastStart,
    val state: TapState?,
) {
    // The folder of an entry without one isn't known yet, so it counts as the same course.
    fun asksFirst(
        picked: StartWish,
        nowMs: Long,
    ) = start.asksFirst(picked.course ?: start.course, nowMs, state)

    fun note(nowMs: Long): StartNote? {
        val words =
            when (state) {
                TapState.RECEIVED -> R.string.start_note_sent
                TapState.WORKING -> R.string.start_note_working
                else -> null
            }
        val isLately = nowMs - start.timestamp in 0 until LastStart.ON_ITS_WAY_MS
        return words?.takeIf { isLately }?.let { StartNote(it, start.timestamp) }
    }
}

/** What to say about an answer to the list, with [kept] still showing if it brought no new one. */
internal fun StartsAnswer.note(kept: KeptStarts?): StartNote? =
    when (this) {
        StartsAnswer.NEW, StartsAnswer.OLDER_RECEIVER -> null
        StartsAnswer.NOT_ALLOWED -> StartNote(R.string.start_note_not_allowed)
        StartsAnswer.NO_ANSWER -> outOfReach(kept)
    }

private fun outOfReach(kept: KeptStarts?) =
    if (kept == null || kept.isOlder) {
        StartNote(R.string.start_note_unreachable)
    } else {
        StartNote(R.string.start_note_old, kept.atMs)
    }

/** What to say about an addition to the queue. */
internal val QueueAnswer.words: Int
    get() =
        when (this) {
            QueueAnswer.DONE -> R.string.start_added
            QueueAnswer.FULL -> R.string.start_queue_full
            QueueAnswer.REFUSED -> R.string.start_add_refused
            QueueAnswer.NO_ANSWER -> R.string.start_not_added
        }
