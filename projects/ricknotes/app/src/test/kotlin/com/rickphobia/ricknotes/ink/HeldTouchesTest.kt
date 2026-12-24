package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.core.ink.ScreenPoint
import org.junit.Assert.assertEquals
import org.junit.Test

class HeldTouchesTest : HeldTouchesSetup() {
    @Test
    fun `without a switch every touch goes on at once`() {
        pen("a")
        tap("undo")
        assertEquals(stroke("a") + listOf("undo down", "undo"), played)
        assertEquals(0, copies)
    }

    @Test
    fun `a stroke after a switch waits for the new page`() {
        touches.switched(place, 2)
        pen("a")
        assertEquals(emptyList<String>(), played)
        replace(first, 2)
        assertEquals("not in the middle of the layout", emptyList<String>(), played)
        run(soon)
        assertEquals(stroke("a"), played)
        assertEquals(0, copies)
        pen("b")
        assertEquals(stroke("a") + stroke("b"), played)
    }

    @Test
    fun `a stroke still going when the page comes goes on live`() {
        touches.switched(place, 2)
        touches.take(Touch(DOWN, "down", ScreenPoint(150f, 150f)))
        replace(first, 2)
        touches.take(Touch(MOVE, "move"))
        runAll()
        touches.take(Touch(UP, "up"))
        assertEquals(listOf("down", "move", "up"), played)
    }

    @Test
    fun `a tap during the wait keeps its place, and the screen follows what came before it`() {
        touches.switched(place, 2)
        pen("a")
        tap("undo")
        pen("b")
        replace(first, 2)
        run(soon)
        assertEquals(stroke("a"), played)
        run(frames)
        run(soon)
        assertEquals(stroke("a") + listOf("undo down", "undo"), played)
        runAll()
        assertEquals(stroke("a") + listOf("undo down", "undo") + stroke("b"), played)
    }

    @Test
    fun `a tap before any stroke, and a pen outside the page, don't wait`() {
        touches.switched(place, 2)
        tap("question 3")
        pen("toolbar", x = 50f)
        assertEquals(listOf("question 3 down", "question 3") + stroke("toolbar"), played)
    }

    @Test
    fun `a held tap that switches again holds what comes after it for that page`() {
        onPlay["question 3"] = { touches.switched(place, 3) }
        touches.switched(place, 2)
        pen("a")
        tap("question 3")
        pen("b")
        val second = replace(first, 2)
        runAll()
        assertEquals(stroke("a") + listOf("question 3 down", "question 3"), played)
        replace(second, 3)
        runAll()
        assertEquals(stroke("a") + listOf("question 3 down", "question 3") + stroke("b"), played)
    }

    @Test
    fun `only the page switched to last ends the wait`() {
        touches.switched(place, 2)
        touches.switched(place, 3)
        pen("a")
        val second = replace(first, 2)
        runAll()
        assertEquals(emptyList<String>(), played)
        replace(second, 3)
        runAll()
        assertEquals(stroke("a"), played)
    }

    @Test
    fun `going back before the new page is made waits for nothing`() {
        touches.switched(place, 2)
        touches.switched(place, 1)
        pen("a")
        assertEquals(stroke("a"), played)
    }

    @Test
    fun `beside a resting palm the page sees one unbroken gesture`() {
        touches.switched(place, 2)
        touches.take(Touch(DOWN, "palm down"))
        touches.take(Touch(PALM_DOWN, "pen down", ScreenPoint(150f, 150f)))
        touches.take(Touch(PEN_UP, "pen up"))
        touches.take(Touch(UP, "palm up"))
        assertEquals(listOf("palm down"), played)
        replace(first, 2)
        runAll()
        assertEquals(listOf("palm down", "pen down", "pen up", "palm up"), played)
    }

    @Test
    fun `hover keeps its order among what is held`() {
        touches.switched(place, 2)
        touches.take(Touch(HOVER, "hover 1"))
        pen("a")
        touches.take(Touch(HOVER, "hover 2"))
        replace(first, 2)
        runAll()
        assertEquals(listOf("hover 1") + stroke("a") + "hover 2", played)
    }

    @Test
    fun `a stroke is dropped to its end when its place closes`() {
        touches.switched(place, 2)
        touches.take(Touch(DOWN, "down", ScreenPoint(150f, 150f)))
        touches.closed(place, first)
        touches.take(Touch(MOVE, "move"))
        touches.take(Touch(UP, "up"))
        runAll()
        assertEquals(emptyList<String>(), played)
        assertEquals(0, copies)
        assertEquals(1, logged.size)
        pen("b")
        assertEquals(stroke("b"), played)
    }

    @Test
    fun `whatever saw a palm hears that the rest of its gesture is off`() {
        touches.switched(place, 2)
        touches.take(Touch(DOWN, "palm down"))
        touches.take(Touch(PALM_DOWN, "pen down", ScreenPoint(150f, 150f)))
        touches.leave()
        touches.take(Touch(UP, "palm up"))
        assertEquals(listOf("palm down", "cancel"), played)
        assertEquals(0, copies)
    }

    @Test
    fun `leaving the app plays what has its page and drops what has none`() {
        touches.switched(place, 2)
        pen("a")
        pen("b")
        val second = replace(first, 2)
        run(soon)
        touches.leave()
        assertEquals(stroke("a") + stroke("b"), played)
        touches.switched(place, 3)
        pen("c")
        touches.leave()
        replace(second, 3)
        runAll()
        assertEquals(stroke("a") + stroke("b"), played)
        assertEquals(0, copies)
    }

    @Test
    fun `nothing is played once the place closed, not even what had its page`() {
        touches.switched(place, 2)
        pen("a")
        pen("b")
        val second = replace(first, 2)
        run(soon)
        touches.closed(place, second)
        runAll()
        assertEquals(stroke("a"), played)
        assertEquals(0, copies)
    }

    @Test
    fun `a page that is never made is waited for 2 seconds, one that is made longer`() {
        touches.switched(place, 2)
        pen("a")
        pass(HeldTouches.LONGEST_UNMADE_MS)
        assertEquals(1, logged.size)
        assertEquals(0, copies)

        touches.switched(place, 2)
        pen("b")
        val second = page(2)
        place.made = second
        pass(HeldTouches.LONGEST_UNMADE_MS)
        assertEquals("still held", 3, copies)
        touches.laidOut(place, second)
        runAll()
        assertEquals(stroke("b"), played)
        pass(HeldTouches.LONGEST_WAIT_MS)
        assertEquals(stroke("b"), played)
    }

    @Test
    fun `a switch in the other Pane leaves a stroke for its own new page`() {
        touches.switched(place, 2)
        pen("a")
        touches.switched(other, 2)
        replace(otherFirst, 2, other)
        runAll()
        assertEquals("not on the page being left", emptyList<String>(), played)
        replace(first, 2)
        runAll()
        assertEquals(stroke("a"), played)
    }

    @Test
    fun `the other Pane closing drops nothing here`() {
        touches.switched(place, 2)
        pen("a")
        touches.switched(other, 2)
        touches.closed(other, otherFirst)
        replace(first, 2)
        runAll()
        assertEquals(stroke("a"), played)
        assertEquals(0, copies)
    }

    @Test
    fun `a place that gives up drops its strokes and the taps after them, not the other Pane's`() {
        touches.switched(place, 2)
        pen("a")
        tap("undo")
        pen("b", x = IN_OTHER)
        tap("undo b")
        pen("c")
        touches.closed(place, first)
        runAll()
        assertEquals(stroke("b") + listOf("undo b down", "undo b"), played)
        assertEquals(0, copies)
    }

    @Test
    fun `a stroke still going in the other Pane goes on when this place gives up`() {
        touches.switched(place, 2)
        pen("a")
        touches.take(Touch(DOWN, "down", ScreenPoint(IN_OTHER, 150f)))
        pass(HeldTouches.LONGEST_UNMADE_MS)
        touches.take(Touch(MOVE, "move"))
        touches.take(Touch(UP, "up"))
        assertEquals(listOf("down", "move", "up"), played)
    }

    @Test
    fun `with both Panes waiting the strokes come in order, whichever page is first`() {
        for (firstToCome in listOf(place, other)) {
            played.clear()
            val olds = listOf(place, other).associateWith { checkNotNull(it.shown) }
            val number = olds.values.first().number + 1
            olds.keys.forEach { touches.switched(it, number) }
            pen("a")
            pen("b", x = IN_OTHER)
            pen("c")
            replace(olds.getValue(firstToCome), number, firstToCome)
            runAll()
            assertEquals(if (firstToCome === place) stroke("a") else emptyList(), played)
            val lastToCome = if (firstToCome === place) other else place
            replace(olds.getValue(lastToCome), number, lastToCome)
            runAll()
            assertEquals(stroke("a") + stroke("b") + stroke("c"), played)
            assertEquals(0, copies)
        }
    }

    @Test
    fun `leaving the app drops what waits and plays the other Pane's`() {
        touches.switched(place, 2)
        pen("a")
        pen("b", x = IN_OTHER)
        touches.leave()
        assertEquals(stroke("b"), played)
        assertEquals(0, copies)
    }
}
