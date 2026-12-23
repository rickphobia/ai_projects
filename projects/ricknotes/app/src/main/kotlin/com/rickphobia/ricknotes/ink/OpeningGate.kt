package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.logging.AppLog

// Checked every frame or so: Ink says nothing when its buffers are open.
private const val LOOK_AGAIN_MS = 16L

// Over twice the longest wait seen, 4 s, on an emulator without a graphics chip that was a few frames behind. Past it
// something is broken, and a page that may stay in memory is better than one that never closes.
internal const val LONGEST_OPENING_MS = 10_000L

/**
 * Passes a page's closing and its new sizes on to Jetpack Ink, but only once Ink has opened both of the page's
 * buffers: closed before that, Ink forgets the first one, and the page stays in memory for good (decision 0014).
 * Nothing waits on the UI thread: the call is passed on [later]. A close that had to wait then also waits for a good
 * moment, because it holds the UI thread up; not if the page is back, which needs its close first.
 * For the UI thread only.
 */
internal class OpeningGate(
    private val isOpening: () -> Boolean,
    private val isGoodMoment: () -> Boolean,
    private val clockMs: () -> Long,
    private val later: (delayMs: Long, task: () -> Unit) -> Unit,
) {
    // At most one of each waits, and the close goes first: a size that came before it no longer counts.
    private var close: (() -> Unit)? = null
    private var resize: (() -> Unit)? = null
    private var waitingSinceMs: Long? = null

    fun close(pass: () -> Unit) {
        close = pass
        resize = null
        if (waitingSinceMs == null) passOn()
    }

    fun resize(pass: () -> Unit) {
        resize = pass
        if (waitingSinceMs == null) passOn()
    }

    private fun passOn() {
        val opening = isOpening()
        val badMoment = waitingSinceMs != null && resize == null && !isGoodMoment()
        if (opening || badMoment) {
            val since = waitingSinceMs ?: clockMs().also { waitingSinceMs = it }
            if (clockMs() - since < LONGEST_OPENING_MS) {
                later(LOOK_AGAIN_MS, ::passOn)
                return
            }
        }
        if (opening) {
            AppLog.w("an Ink page didn't finish opening in $LONGEST_OPENING_MS ms: it may stay in memory")
        } else {
            waitingSinceMs?.let { AppLog.d("an Ink page was still opening: closed ${clockMs() - it} ms late") }
        }
        val waiting = listOfNotNull(close, resize)
        close = null
        resize = null
        waitingSinceMs = null
        waiting.forEach { it() }
    }
}
