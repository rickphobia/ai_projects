package com.rickphobia.ricknotes.core.session

/**
 * When the next save runs, for [AutoSave] and the scratch pad. A save waits [SAVE_DELAY_MS] after
 * the last change, so a burst of strokes is one save, but starts at most [LONGEST_WAIT_MS] after the
 * oldest change no save has taken, so writing without a pause is saved too. After a failed save
 * only the retry is waiting, [RETRY_DELAY_MS] later: more changes neither put it off nor bring it
 * forward, so a failing disk isn't written to more often because the pen is moving.
 *
 * It has no lock of its own: call everything with the owner's lock held, the one its changes are
 * made under. [save] runs on the clock's thread without it.
 */
internal class SaveSchedule(
    private val clock: Clock,
    private val save: () -> Unit,
) {
    private var next: Scheduled? = null
    private var retryWaiting = false

    // The latest the oldest change not yet taken by a save may wait; null when there is none.
    private var latestMs: Long? = null

    fun changed() {
        if (retryWaiting) return
        val now = clock.nowMs()
        // The smaller of the two, so a wall clock set back can't lengthen the wait.
        val latest = minOf(latestMs ?: Long.MAX_VALUE, now + LONGEST_WAIT_MS)
        latestMs = latest
        schedule((latest - now).coerceIn(0, SAVE_DELAY_MS))
    }

    /** A save is taking every change made so far: nothing waits until the next change or [failed]. */
    fun started() {
        next?.cancel()
        next = null
        retryWaiting = false
        latestMs = null
    }

    /** The save that last [started] didn't reach the file: it is tried again, with any changes since. */
    fun failed() {
        retryWaiting = true
        schedule(RETRY_DELAY_MS)
    }

    private fun schedule(delayMs: Long) {
        next?.cancel()
        next = clock.schedule(delayMs, save)
    }

    companion object {
        /** A save happens this long after the last change: soon enough that a force-close loses little. */
        const val SAVE_DELAY_MS = 2_000L

        /** While changes keep coming, a save starts at most this long after the oldest unsaved one. */
        const val LONGEST_WAIT_MS = 10_000L

        /** A failed save is tried again this often until it works. */
        const val RETRY_DELAY_MS = 5_000L
    }
}
