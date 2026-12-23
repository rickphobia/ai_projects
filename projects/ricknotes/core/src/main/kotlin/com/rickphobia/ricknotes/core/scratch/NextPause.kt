package com.rickphobia.ricknotes.core.scratch

/**
 * Keeps a double tap on Next from skipping something. After a tap Next is off until something new
 * arrives, or for [OFF_MS], and in any case while it is still on its way. Times come from one clock
 * that never goes back.
 */
class NextPause {
    private var tappedMs: Long? = null
    private var onItsWay = false
    private var arrived = false

    /** Next was tapped. False means it was off, and the tap counts for nothing. */
    @Synchronized
    fun tap(nowMs: Long): Boolean {
        if (isOff(nowMs)) return false
        tappedMs = nowMs
        onItsWay = true
        arrived = false
        return true
    }

    /** The last Next has gone, one way or the other, or couldn't be [sent] at all. */
    @Synchronized
    fun ended(sent: Boolean) {
        onItsWay = false
        if (!sent) tappedMs = null
    }

    /** A Lesson or a question came. */
    @Synchronized
    fun arrived() {
        arrived = true
    }

    @Synchronized
    fun isOff(nowMs: Long): Boolean {
        val sinceMs = nowMs - (tappedMs ?: return false)
        return if (arrived) sinceMs < ScratchPad.DOUBLE_TAP_MS else onItsWay || sinceMs < OFF_MS
    }

    companion object {
        const val OFF_MS = 5_000L
    }
}
