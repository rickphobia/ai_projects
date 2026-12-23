package com.rickphobia.ricknotes.core.scratch

/**
 * Which of the asked questions still without a page comes next, by their IDs: when each was asked, in
 * ms. One queue outlives its panel, so a turned screen doesn't make old questions arrive again.
 */
class AskedQueue(
    private val nowMs: () -> Long,
) {
    private val known = mutableSetOf<Long>()

    /** The question on the page showing, which a panel made anew opens again if it still has no page. */
    var showing: Long? = null

    /**
     * The oldest of the [waiting] questions that wasn't there the last time, or null. One asked over
     * a day ago is left to the badge: it was passed over, and nobody is waiting for its answer.
     */
    fun arrived(waiting: List<Long>): Long? = waiting.filter(known::add).filter(::isRecent).minOrNull()

    /** What a tap on the badge opens while [current] shows. Tapping again goes round all of them. */
    fun next(
        waiting: List<Long>,
        current: Long?,
    ): Long? {
        val all = (waiting + listOfNotNull(current)).distinct().sorted()
        val inTurn = all.filter(::isRecent) + all.filterNot(::isRecent)
        val place = inTurn.indexOf(current) + 1
        return (inTurn.drop(place) + inTurn.take(place)).firstOrNull { it in waiting }
    }

    private fun isRecent(askedMs: Long) = nowMs() - askedMs < RECENT_MS

    private companion object {
        const val RECENT_MS = 24 * 60 * 60 * 1000L
    }
}
