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
 * Each place, so each Pane, waits for its own page and drops only its own strokes. All share one queue, so touches are
 * played in the order they were made.
 *
 * Main thread only, like every touch.
 */
internal class HeldTouches<T>(
    private val player: TouchPlayer<T>,
    private val times: ScreenTimes,
    private val log: (String) -> Unit,
) {
    private val waits = PageWaits()
    private val held = HeldQueue(player)
    private var playing = false

    // The start of the gesture going on was dropped, so the rest of it means nothing.
    private var dropping = false

    /** Whether a stroke waits, in any place. */
    val holdsStroke: Boolean get() = held.penStrokes > 0

    /** Plays [touch] now, or keeps it for later. */
    fun take(touch: T): Boolean {
        if (player.begins(touch)) dropping = false
        if (dropping && player.inGesture(touch)) {
            dropping = !player.ends(touch)
        } else if (held.first == null && !mustWait(touch)) {
            return player.play(touch)
        } else {
            held.add(touch, player.penDown(touch)?.let(waits::placeAt))
        }
        return true
    }

    private fun mustWait(touch: T) = player.penDown(touch)?.let(waits::at) != null

    /** Page [number] is to take the place of the one shown in [place]. */
    fun switched(
        place: PagePlace,
        number: Int,
    ) {
        val waiting = waits[place]
        val shown = place.shown
        if (shown?.number == number) {
            if (waiting != null) arrived(waiting)
            return
        }
        // With no page there before, this is no switch, and nobody knows yet where the page will be.
        val area = shown?.area?.invoke() ?: waiting?.area ?: return
        val now = PageWait(place, number, area, times.nowMs())
        waits += now
        // A frame more, or a screen that was too busy to make the page would never get to.
        times.after(LONGEST_UNMADE_MS) {
            times.afterFrame {
                if (waits[place] === now && place.made?.number != number) giveUp(place, "no page was made")
            }
        }
        times.after(LONGEST_WAIT_MS) { if (waits[place] === now) giveUp(place, "it wasn't laid out") }
    }

    fun laidOut(
        place: PagePlace,
        page: HeldPage,
    ) {
        place.shown = page
        waits.shows(place)
        waits[place]?.takeIf { it.number == page.number }?.let(::arrived)
    }

    fun closed(
        place: PagePlace,
        page: HeldPage,
    ) {
        if (place.shown === page) {
            place.shown = null
            waits.showsNothing(place)
        }
        if (place.made === page) place.made = null
        // A page is made before the one it replaces closes. So with none made, the whole place went away.
        if (place.made == null) giveUp(place, "its place closed")
    }

    /** The app goes to the background: nothing is kept for when it comes back. */
    fun leave() {
        while (true) {
            while (held.first?.let(::mustWait) == false) held.playFirst()
            giveUp(waits.first?.place ?: return, "the app was left")
        }
    }

    private fun arrived(wait: PageWait) {
        waits.end(wait.place)
        if (held.first == null) return
        val kept = held.penStrokesFor(wait.place)
        if (kept > 0) log("kept $kept pen strokes for a page that took ${times.nowMs() - wait.sinceMs} ms to come")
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

    private fun giveUp(
        place: PagePlace,
        why: String,
    ) {
        val waited = waits.end(place)?.let { times.nowMs() - it.sinceMs }
        val before = held.penStrokes
        if (held.drop(place)) dropping = true
        val dropped = before - held.penStrokes
        if (dropped > 0) log("dropped $dropped pen strokes made before their page came, waited $waited ms: $why")
        // What was made for another place may have waited only for these.
        if (held.first != null) playLater(times::soon)
    }

    companion object {
        /** For a page to be made: twice the longest it took to come in 960 switches on a slow emulator. */
        const val LONGEST_UNMADE_MS = 2_000L

        /** For a page to be laid out. Waiting beats losing the stroke, but a screen that hangs must end some time. */
        const val LONGEST_WAIT_MS = 10_000L
    }
}
