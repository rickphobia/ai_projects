package com.rickphobia.ricknotes.ink

/** The touches kept back, in the order they came. Each is a copy, recycled once it is played or dropped. */
internal class HeldQueue<T>(
    private val player: TouchPlayer<T>,
) {
    /** A [touch], and the [place] whose page a pen came down on with it. */
    private class Held<T>(
        val touch: T,
        val place: PagePlace?,
    )

    private val touches = ArrayDeque<Held<T>>()

    val first: T? get() = touches.firstOrNull()?.touch

    val penStrokes: Int get() = touches.count { player.penDown(it.touch) != null }

    fun penStrokesFor(place: PagePlace): Int = touches.count { it.place === place }

    fun add(
        touch: T,
        place: PagePlace?,
    ) {
        touches += Held(player.copy(touch), place)
    }

    fun playFirst() {
        val touch = touches.removeFirst().touch
        player.play(touch)
        player.recycle(touch)
    }

    /**
     * Drops the gestures made for [place], and says whether the last one is among them and still going on. What follows
     * them without a pen on another page goes too: an Undo would take back an older stroke than it was meant for.
     */
    fun drop(place: PagePlace): Boolean {
        var follows = false
        val dropped =
            gestures().filter { gesture ->
                val places = gesture.mapNotNull { it.place }
                if (places.isNotEmpty()) follows = place in places
                follows
            }
        val all = dropped.flatten()
        if (all.isEmpty()) return false
        val last = all.lastOrNull { player.inGesture(it.touch) }
        val goesOn = all.last() === touches.last() && last?.let { !player.ends(it.touch) } == true
        // Its beginning was played, so whatever has it must hear that the rest won't come.
        val begun = all.first().takeIf { it === touches.first() && !player.begins(it.touch) }
        begun?.let { player.cancel(it.touch) }
        touches.removeAll(all)
        all.forEach { player.recycle(it.touch) }
        return goesOn
    }

    private fun gestures(): List<List<Held<T>>> {
        val gestures = mutableListOf<MutableList<Held<T>>>()
        for (held in touches) {
            if (gestures.isEmpty() || player.begins(held.touch)) gestures += mutableListOf<Held<T>>()
            gestures.last() += held
        }
        return gestures
    }
}
