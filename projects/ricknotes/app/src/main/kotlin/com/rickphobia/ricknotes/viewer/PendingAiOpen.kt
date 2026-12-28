package com.rickphobia.ricknotes.viewer

/**
 * Remembers that a page Ask wants to open the AI panel on the page once the pen is away.
 * Opens once; any own panel tap or leaving the Document cancels it.
 */
internal class PendingAiOpen(
    private val open: () -> Unit,
) {
    var waiting: Boolean = false
        private set

    /** Opens at once when the pen isn't busy; otherwise waits until [openIfReady] sees it away. */
    fun request(penIsBusy: Boolean) {
        if (!penIsBusy) {
            waiting = false
            open()
        } else {
            waiting = true
        }
    }

    /** Opens once if waiting and [penIsBusy] is false. */
    fun openIfReady(penIsBusy: Boolean) {
        if (!waiting || penIsBusy) return
        waiting = false
        open()
    }

    /** Drops any waiting open (own panel tap or Document leaving the screen). */
    fun cancel() {
        waiting = false
    }
}
