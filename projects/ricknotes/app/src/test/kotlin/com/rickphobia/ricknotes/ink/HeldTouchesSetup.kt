package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.core.ink.ScreenPoint
import org.junit.Assert.assertEquals

internal const val DOWN = "down"
internal const val PALM_DOWN = "palm"
internal const val MOVE = "move"
internal const val PEN_UP = "pen up"
internal const val UP = "up"
internal const val HOVER = "hover"

/** A window whose touches, frames and time are the test's own, with page 1 of [place] laid out. */
abstract class HeldTouchesSetup {
    internal data class Touch(
        val kind: String,
        val name: String,
        val penAt: ScreenPoint? = null,
        val isCopy: Boolean = false,
    )

    internal val played = mutableListOf<String>()
    internal val onPlay = mutableMapOf<String, () -> Unit>()
    internal val logged = mutableListOf<String>()
    internal val soon = ArrayDeque<() -> Unit>()
    internal val frames = ArrayDeque<() -> Unit>()
    internal val timers = mutableListOf<Pair<Long, () -> Unit>>()
    internal var now = 0L
    internal var copies = 0

    internal val player =
        object : TouchPlayer<Touch> {
            override fun penDown(touch: Touch) = touch.penAt

            override fun begins(touch: Touch) = touch.kind == DOWN

            override fun ends(touch: Touch) = touch.kind == UP

            override fun inGesture(touch: Touch) = touch.kind != HOVER

            override fun copy(touch: Touch) = touch.copy(isCopy = true).also { copies++ }

            override fun play(touch: Touch): Boolean {
                played += touch.name
                onPlay[touch.name]?.invoke()
                return true
            }

            override fun cancel(touch: Touch) {
                played += "cancel"
            }

            override fun recycle(touch: Touch) {
                assertEquals("only its own copies", true, touch.isCopy)
                copies--
            }
        }
    private val times =
        object : ScreenTimes {
            override fun soon(task: () -> Unit) {
                soon += task
            }

            override fun afterFrame(task: () -> Unit) {
                frames += task
            }

            override fun after(
                ms: Long,
                task: () -> Unit,
            ) {
                timers += now + ms to task
            }

            override fun nowMs() = now
        }
    internal val touches = HeldTouches(player, times, logged::add)
    internal val place = PagePlace()
    internal val first = open(1)

    internal fun page(number: Int) = HeldPage(number) { WindowArea(100f, 100f, 200f, 200f) }

    internal fun open(number: Int) =
        page(number).also {
            place.made = it
            touches.laidOut(place, it)
        }

    /** As Compose does it: the new page is made, the old one closes, the new one is laid out. */
    internal fun replace(
        old: HeldPage,
        number: Int,
    ): HeldPage {
        val new = page(number)
        place.made = new
        touches.closed(place, old)
        touches.laidOut(place, new)
        return new
    }

    internal fun pen(
        name: String,
        x: Float = 150f,
    ) {
        touches.take(Touch(DOWN, "$name down", ScreenPoint(x, 150f)))
        touches.take(Touch(MOVE, "$name move"))
        touches.take(Touch(UP, "$name up"))
    }

    internal fun tap(name: String) {
        touches.take(Touch(DOWN, "$name down"))
        touches.take(Touch(UP, name))
    }

    internal fun run(queue: ArrayDeque<() -> Unit>) = List(queue.size) { queue.removeFirst() }.forEach { it() }

    internal fun runAll() {
        while (soon.isNotEmpty() || frames.isNotEmpty()) {
            run(soon)
            run(frames)
        }
    }

    internal fun pass(ms: Long) {
        now += ms
        val due = timers.filter { it.first <= now }
        timers.removeAll(due)
        due.forEach { it.second() }
        runAll()
    }

    internal fun stroke(name: String) = listOf("$name down", "$name move", "$name up")
}
