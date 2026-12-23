package com.rickphobia.ricknotes.ink

// Longer than the gap between a tap that turns the page and the stroke after it, or between two strokes of a word.
internal const val QUIET_MS = 500L

/**
 * When closing an old page disturbs nobody. It can hold the UI thread for 0.2 s on a slow machine, and a stroke that
 * reaches the app between the tap that turns the page and the new page coming is lost or lands on the old page
 * (decision 0014). So not then: just after a page came, or once nothing has touched the screen for [QUIET_MS]. A pen
 * kept waiting just after a page came still writes on that page.
 *
 * For the UI thread only.
 */
internal class ClosingMoment(
    private val clockMs: () -> Long,
) {
    private var touchedSincePageCame = false
    private var touching = false
    private var touchedMs = 0L

    val isNow: Boolean
        get() = !touchedSincePageCame || (!touching && clockMs() - touchedMs >= QUIET_MS)

    /** Every touch on the app's window, before anything acts on it; [lifted] once the last finger or pen is up. */
    fun touched(lifted: Boolean) {
        touchedSincePageCame = true
        touching = !lifted
        touchedMs = clockMs()
    }

    fun pageCame() {
        touchedSincePageCame = false
    }
}
