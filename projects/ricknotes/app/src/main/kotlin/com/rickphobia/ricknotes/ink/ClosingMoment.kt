package com.rickphobia.ricknotes.ink

// Longer than the gap between a tap that turns the page and the stroke after it, or between two strokes of a word.
internal const val QUIET_MS = 500L

/**
 * When closing an old page disturbs nobody. It holds the UI thread until Android's render thread is free, up to 0.4 s
 * on a slow machine, and a stroke that comes down between the tap that turns the page and the new page is lost or
 * lands on the old page (decision 0014). So the old page closes once the new one is drawn, which leaves the render
 * thread free, if nothing has touched the screen since the new one came; or else in the first [QUIET_MS] without a touch.
 *
 * For the UI thread only.
 */
internal class ClosingMoment(
    private val clockMs: () -> Long,
) {
    private var pageIsDrawn = true
    private var latest = 0
    private var touching = false
    private var touchedMs = 0L

    val isNow: Boolean
        get() = pageIsDrawn || (!touching && clockMs() - touchedMs >= QUIET_MS)

    /** Every touch on the app's window, before anything acts on it; [lifted] once the last finger or pen is up. */
    fun touched(lifted: Boolean) {
        latest++
        pageIsDrawn = false
        touching = !lifted
        touchedMs = clockMs()
    }

    /** A new page came. Returns what to call once it is drawn. */
    fun pageCame(): () -> Unit {
        val came = ++latest
        pageIsDrawn = false
        return { if (latest == came) pageIsDrawn = true }
    }
}
