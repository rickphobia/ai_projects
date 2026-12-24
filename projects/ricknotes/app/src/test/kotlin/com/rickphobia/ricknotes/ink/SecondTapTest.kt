package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.core.ink.ScreenPoint
import org.junit.Assert.assertEquals
import org.junit.Test

private const val CANCEL = "cancel all"
private const val SLOP = 16f

class SecondTapTest : HeldTouchesSetup() {
    private val at = mutableMapOf<String, ScreenPoint?>()
    private val spots =
        object : TouchSpots<Touch> {
            override fun timeMs(touch: Touch) = now

            override fun single(touch: Touch) = at[touch.name]
        }
    private val second = SecondTap(player, spots) { SLOP }

    /** The pen, or with no [x] more than one pointer. */
    private fun send(
        kind: String,
        name: String,
        x: Float?,
    ) {
        at[name] = x?.let { ScreenPoint(it, 150f) }
        val pen = ScreenPoint(x ?: 150f, 150f).takeIf { kind == DOWN || kind == PALM_DOWN }
        second.take(Touch(kind, name, pen), touches::take)
    }

    private fun write() {
        send(DOWN, "a down", 150f)
        send(MOVE, "a move", 155f)
        send(UP, "a up", 180f)
    }

    private fun dot() {
        send(DOWN, "dot down", 150f)
        send(MOVE, "dot move", 155f)
        send(UP, "dot up", 155f)
    }

    private val dotPlayed = listOf("dot down", "dot move", "dot up")

    @Test
    fun `with no menu closed every touch goes straight on`() {
        send(DOWN, "a down", 150f)
        assertEquals(listOf("a down"), played)
        send(UP, "a up", 150f)
        assertEquals(listOf("a down", "a up"), played)
        assertEquals(0, copies)
    }

    @Test
    fun `the second tap is dropped, and only that one`() {
        second.menuClosed(now)
        now += 200
        dot()
        assertEquals(emptyList<String>(), played)
        assertEquals(0, copies)
        dot()
        assertEquals(dotPlayed, played)
    }

    @Test
    fun `a dot made later stays`() {
        second.menuClosed(now)
        now += SecondTap.DOUBLE_TAP_MS + 1
        dot()
        assertEquals(dotPlayed, played)
    }

    @Test
    fun `a short stroke is kept from its first point`() {
        second.menuClosed(now)
        write()
        assertEquals(stroke("a"), played)
        assertEquals(0, copies)
    }

    @Test
    fun `what may be a stroke counts as held until it is played or dropped`() {
        second.menuClosed(now)
        send(DOWN, "a down", 150f)
        assertEquals(true, second.holdsStroke)
        send(MOVE, "a move", 180f)
        assertEquals(false, second.holdsStroke)
        send(UP, "a up", 180f)
        second.menuClosed(now)
        dot()
        assertEquals(false, second.holdsStroke)
    }

    @Test
    fun `a pen beside a palm that came first is not held up`() {
        second.menuClosed(now)
        send(DOWN, "palm", 500f)
        send(PALM_DOWN, "pen down", null)
        assertEquals(listOf("palm", "pen down"), played)
        assertEquals(0, copies)
    }

    @Test
    fun `hover passes a held touch by`() {
        second.menuClosed(now)
        send(DOWN, "down", 150f)
        send(HOVER, "hover", 150f)
        assertEquals(listOf("hover"), played)
    }

    @Test
    fun `a gesture called off is called off for the page too`() {
        second.menuClosed(now)
        send(DOWN, "down", 150f)
        send(CANCEL, "cancelled", null)
        assertEquals(listOf("down", "cancelled"), played)
    }

    @Test
    fun `a stroke after a menu that closed during a switch waits for the new page`() {
        touches.switched(place, 2)
        second.menuClosed(now)
        write()
        assertEquals(emptyList<String>(), played)
        replace(first, 2)
        runAll()
        assertEquals(stroke("a"), played)
        assertEquals(0, copies)
    }

    @Test
    fun `a second tap during a switch leaves nothing for the new page`() {
        touches.switched(place, 2)
        second.menuClosed(now)
        dot()
        replace(first, 2)
        runAll()
        assertEquals(emptyList<String>(), played)
        assertEquals(0, copies)
    }
}
