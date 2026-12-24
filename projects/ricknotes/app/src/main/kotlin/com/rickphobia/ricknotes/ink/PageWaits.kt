package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.core.ink.ScreenPoint

/** Page [number] is to come in [place], in [area] of the window. */
internal class PageWait(
    val place: PagePlace,
    val number: Int,
    val area: WindowArea,
    val sinceMs: Long,
)

/** Which places wait for a page, each for one, and whose page is where in the window. */
internal class PageWaits {
    private val waits = mutableMapOf<PagePlace, PageWait>()

    // Those with a page on the screen.
    private val places = mutableSetOf<PagePlace>()

    val first: PageWait? get() = waits.values.firstOrNull()

    operator fun get(place: PagePlace): PageWait? = waits[place]

    /** In place of the one its place had. */
    operator fun plusAssign(wait: PageWait) {
        waits[wait.place] = wait
    }

    fun end(place: PagePlace): PageWait? = waits.remove(place)

    fun shows(place: PagePlace) {
        places += place
    }

    fun showsNothing(place: PagePlace) {
        places -= place
    }

    /** The wait for the page that comes at [at]. */
    fun at(at: ScreenPoint): PageWait? = waits.values.find { at in it.area }

    /** The place whose page is at [at], or comes there. */
    fun placeAt(at: ScreenPoint): PagePlace? =
        at(at)?.place ?: places.find { place -> place.shown?.let { at in it.area() } == true }
}
