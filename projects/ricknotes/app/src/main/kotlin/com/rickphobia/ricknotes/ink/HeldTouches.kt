package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.core.ink.ScreenPoint

/** A part of the window, in its pixels. */
internal data class WindowArea(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    operator fun contains(at: ScreenPoint) = at.x in left..right && at.y in top..bottom
}

/** One page for the pen, [number] among those that take turns in its place. [area] is where it is now. */
internal class HeldPage(
    val number: Int,
    val area: () -> WindowArea,
)

/** Where pages take turns, one at a time. */
internal class PagePlace {
    /** The newest page made for this place, on the screen or not yet. */
    var made: HeldPage? = null

    /** The page laid out here, which gets what the pen does. */
    var shown: HeldPage? = null
}

/** What [HeldTouches] needs of the touches [T]. */
internal interface TouchPlayer<T> {
    /** Where a pen comes down with [touch], if one does. */
    fun penDown(touch: T): ScreenPoint?

    /** Whether [touch] is the first of a gesture. */
    fun begins(touch: T): Boolean

    /** Whether [touch] is the last of a gesture. */
    fun ends(touch: T): Boolean

    /** Hover and the mouse wheel are no part of a gesture. */
    fun inGesture(touch: T): Boolean

    /** The same touch to keep: Android uses its own again. */
    fun copy(touch: T): T

    fun play(touch: T): Boolean

    /** Calls off the gesture [touch] is part of. */
    fun cancel(touch: T)

    fun recycle(touch: T)
}

/** When things run on the screen's thread. */
internal interface ScreenTimes {
    /** Runs [task] once what runs now is done. */
    fun soon(task: () -> Unit)

    /** Runs [task] once the screen has followed what was played. */
    fun afterFrame(task: () -> Unit)

    fun after(
        ms: Long,
        task: () -> Unit,
    )

    fun nowMs(): Long
}

/**
 * Holds what the pen does from a switch to another page until that page is laid out, then plays it to that page.
 *
 * It holds from the first pen that comes down where the page will be, and then every touch after it, so an Undo or
 * another tool keeps its place among the strokes. If the page doesn't come, what was held is dropped: it was meant
 * neither for the page being left nor for what is there later.
 *
 * Main thread only, like every touch.
 */
internal class HeldTouches<T>(
    private val player: TouchPlayer<T>,
    private val times: ScreenTimes,
    private val log: (String) -> Unit,
) {
    private class Wait(
        val place: PagePlace,
        val number: Int,
        val area: WindowArea,
        val sinceMs: Long,
    )

    private var wait: Wait? = null

    // The place of the last wait: what is held was made for it.
    private var heldFor: PagePlace? = null
    private val held = HeldQueue(player)
    private var playing = false

    // The start of the gesture going on was dropped, so the rest of it means nothing.
    private var dropping = false

    /** Plays [touch] now, or keeps it for later. */
    fun take(touch: T): Boolean {
        if (player.begins(touch)) dropping = false
        if (dropping && player.inGesture(touch)) {
            dropping = !player.ends(touch)
        } else if (held.first == null && !mustWait(touch)) {
            return player.play(touch)
        } else {
            held.add(touch)
        }
        return true
    }

    private fun mustWait(touch: T): Boolean {
        val area = wait?.area ?: return false
        return player.penDown(touch)?.let { it in area } == true
    }

    /** Page [number] is to take the place of the one shown in [place]. */
    fun switched(
        place: PagePlace,
        number: Int,
    ) {
        val waiting = wait?.takeIf { it.place === place }
        val shown = place.shown
        if (shown?.number == number) {
            if (waiting != null) arrived()
            return
        }
        // With no page there before, this is no switch, and nobody knows yet where the page will be.
        val area = shown?.area?.invoke() ?: waiting?.area ?: return
        val now = Wait(place, number, area, times.nowMs())
        wait = now
        heldFor = place
        // A frame more, or a screen that was too busy to make the page would never get to.
        times.after(LONGEST_UNMADE_MS) {
            times.afterFrame { if (wait === now && place.made?.number != number) giveUp("no page was made") }
        }
        times.after(LONGEST_WAIT_MS) { if (wait === now) giveUp("it wasn't laid out") }
    }

    fun laidOut(
        place: PagePlace,
        page: HeldPage,
    ) {
        place.shown = page
        if (wait?.place === place && wait?.number == page.number) arrived()
    }

    fun closed(
        place: PagePlace,
        page: HeldPage,
    ) {
        if (place.shown === page) place.shown = null
        if (place.made === page) place.made = null
        // A page is made before the one it replaces closes. So with none made, the whole place went away.
        if (place === heldFor && place.made == null) giveUp("its place closed")
    }

    /** The app goes to the background: nothing is kept for when it comes back. */
    fun leave() {
        while (wait == null && held.first != null) held.playFirst()
        giveUp("the app was left")
    }

    private fun arrived() {
        val waited = wait?.let { times.nowMs() - it.sinceMs }
        wait = null
        if (held.first == null) return
        log("kept ${held.penStrokes} pen strokes for a page that took $waited ms to come")
        // Not at once: this is the middle of a layout, and Compose can't take a touch then.
        playLater(times::soon)
    }

    private fun playLater(run: (() -> Unit) -> Unit) {
        if (playing) return
        playing = true
        run {
            playing = false
            playGesture()
        }
    }

    // One gesture at a time: a button may work only once the screen shows what the gesture before it did.
    private fun playGesture() {
        var played = false
        while (true) {
            val next = held.first?.takeUnless(::mustWait) ?: return
            if (played && player.begins(next)) return playLater(times::afterFrame)
            held.playFirst()
            played = true
        }
    }

    private fun giveUp(why: String) {
        val waited = wait?.let { times.nowMs() - it.sinceMs }
        wait = null
        heldFor = null
        if (held.first == null) return
        log("dropped ${held.penStrokes} pen strokes made before their page came, waited $waited ms: $why")
        dropping = held.drop()
    }

    companion object {
        /** For a page to be made: twice the longest it took to come in 960 switches on a slow emulator. */
        const val LONGEST_UNMADE_MS = 2_000L

        /** For a page to be laid out. Waiting beats losing the stroke, but a screen that hangs must end some time. */
        const val LONGEST_WAIT_MS = 10_000L
    }
}

/** The touches kept back, in the order they came. Each is a copy, recycled once it is played or dropped. */
private class HeldQueue<T>(
    private val player: TouchPlayer<T>,
) {
    private val touches = ArrayDeque<T>()

    val first: T? get() = touches.firstOrNull()

    val penStrokes: Int get() = touches.count { player.penDown(it) != null }

    fun add(touch: T) {
        touches += player.copy(touch)
    }

    fun playFirst() {
        val touch = touches.removeFirst()
        player.play(touch)
        player.recycle(touch)
    }

    /** Drops them all, and says whether the last gesture among them is still going on. */
    fun drop(): Boolean {
        // Its beginning was played, so whatever has it must hear that the rest won't come.
        touches.first().takeUnless(player::begins)?.let(player::cancel)
        val goesOn = touches.lastOrNull(player::inGesture)?.let { !player.ends(it) } == true
        touches.forEach(player::recycle)
        touches.clear()
        return goesOn
    }
}
