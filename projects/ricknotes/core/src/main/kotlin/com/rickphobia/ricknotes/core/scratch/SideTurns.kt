package com.rickphobia.ricknotes.core.scratch

/** A side of the Document screen that can be written on. */
enum class WritingSide { PAGE, SCRATCH_PAD }

/**
 * Which writing side shows beside the AI panel once something arrives from the study chat: a Lesson
 * turns to the page and an asked question to the scratch pad. A Reply turns nothing, so it is never
 * told here. It turns only if the student hasn't written since the last tap that sent something.
 * Otherwise that side gets a dot, so the page never jumps away while it is written on.
 */
class SideTurns {
    private class Arrival(
        val side: WritingSide,
        val atMs: Long,
    )

    private var written = false
    private var latest: Arrival? = null

    /** The sides with something new that the student hasn't turned to yet. */
    var dots: Set<WritingSide> = emptySet()
        private set

    /** The student wrote, erased or moved ink, on either side. */
    fun wrote() {
        written = true
    }

    /** The student sent something, and so waits for what comes next. */
    fun sent() {
        written = false
    }

    /** Something made at [atMs] arrived that belongs beside [side]. The newest one decides. */
    fun arrived(
        side: WritingSide,
        atMs: Long,
    ) {
        val before = latest
        if (before == null || before.atMs <= atMs) latest = Arrival(side, atMs)
        val passedOver = if (latest === before) side else before?.side
        if (passedOver != null && passedOver != latest?.side) dots += passedOver
    }

    /** The side to turn to now, or null to stay at [showing]. While [penIsBusy] it is put off. */
    fun turn(
        showing: WritingSide,
        penIsBusy: Boolean,
    ): WritingSide? {
        val other = latest?.side?.takeIf { it != showing }
        val turns = other != null && !written
        if (turns && penIsBusy) return null
        latest = null
        if (other != null && written) dots += other
        return other.takeIf { turns }
    }

    /** The student sees [side] now. */
    fun shown(side: WritingSide) {
        dots -= side
    }
}
