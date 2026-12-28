package com.rickphobia.ricknotes.viewer

/**
 * Remembers that a page Ask wants to open the AI panel on the page once it goes out and the pen is away.
 * Armed at pen lift while the AI panel is off; opens once; any own panel tap or leaving the Tab cancels it.
 */
internal class PendingAiOpen(
    private val open: () -> Unit,
) {
    private var armed: Boolean = false

    var waiting: Boolean = false
        private set

    /** Arms this page Ask to open the AI panel once it goes out. */
    fun arm() {
        armed = true
    }

    /** Clears an armed page Ask without dropping a wait already started. */
    fun disarm() {
        armed = false
    }

    /** Opens at once when armed and the pen isn't busy; otherwise waits until [openIfReady] sees it away. */
    fun request(penIsBusy: Boolean) {
        if (!armed) return
        armed = false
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

    /** Disarms and drops any waiting open (own panel tap or Document hidden/leaving the screen). */
    fun cancel() {
        armed = false
        waiting = false
    }
}
