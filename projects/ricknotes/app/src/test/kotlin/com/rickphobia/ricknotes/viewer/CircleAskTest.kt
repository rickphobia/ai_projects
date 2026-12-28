package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.session.Scheduled
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class CircleAskTest {
    private var scheduledDelay = -1L
    private var timerTask: (() -> Unit)? = null
    private var now = 1_000L
    private var sentCount = 0
    private val logs = mutableListOf<String>()
    private val ask =
        CircleAsk(
            log = logs::add,
            later = { delayMs, task ->
                scheduledDelay = delayMs
                timerTask = task
                Scheduled { timerTask = null }
            },
            nowMs = { now },
        )
    private val page = AskTarget.Page(PageId("p1"))
    private val question = AskTarget.Question(1)

    @Test
    fun `toggle turns circling on and off, and turnOff leaves a pending Undo alone`() {
        assertFalse(ask.isActive)
        ask.toggle()
        assertTrue(ask.isActive)
        ask.toggle()
        assertFalse(ask.isActive)

        ask.toggle()
        ask.turnOff()
        assertFalse(ask.isActive)

        ask.toggle()
        assertTrue(ask.down(page, PagePoint(10f, 10f)))
        ask.up { _, _, _ -> { sentCount++ } }
        assertFalse(ask.isActive)
        assertTrue(ask.isPending)
        ask.turnOff()
        assertTrue("turnOff must not cancel Undo", ask.isPending)
        assertEquals(0, sentCount)
    }

    @Test
    fun `a slip or cancel keeps circling on and schedules nothing`() {
        ask.toggle()
        assertTrue(ask.down(page, PagePoint(10f, 10f)))
        ask.moveTo(page, PagePoint(12f, 12f))
        ask.up { _, _, _ -> null }
        assertTrue(ask.isActive)
        assertFalse(ask.isPending)
        assertNull(ask.loop)
        assertNull(timerTask)

        assertTrue(ask.down(question, PagePoint(20f, 20f)))
        ask.cancel()
        assertTrue(ask.isActive)
        assertNull(ask.loop)
    }

    @Test
    fun `lifting freezes the time, turns circling off, and sends after 3 seconds`() {
        var lifted = -1L
        ask.toggle()
        now = 2_345L
        assertTrue(ask.down(page, PagePoint(10f, 10f)))
        ask.moveTo(page, PagePoint(60f, 60f))
        ask.up { target, points, liftedMs ->
            assertEquals(page, target)
            assertEquals(2, points.size)
            lifted = liftedMs
            { sentCount++ }
        }
        assertEquals(2_345L, lifted)
        assertFalse(ask.isActive)
        assertTrue(ask.isPending)
        assertNotNull("loop stays drawn during Undo", ask.loop)
        assertEquals(CircleAsk.UNDO_MS, scheduledDelay)
        assertEquals(0, sentCount)

        // Next pen down does not start a circle because circling turned off on lift.
        assertFalse(ask.down(page, PagePoint(0f, 0f)))

        checkNotNull(timerTask)()
        assertFalse(ask.isPending)
        assertNull(ask.loop)
        assertEquals(1, sentCount)
    }

    @Test
    fun `undo drops the loop, cancels the timer, and sends nothing`() {
        ask.toggle()
        assertTrue(ask.down(question, PagePoint(10f, 10f)))
        ask.up { _, _, _ -> { sentCount++ } }
        ask.undo()
        assertFalse(ask.isPending)
        assertNull(ask.loop)
        assertNull(timerTask)
        ask.settle()
        assertEquals(0, sentCount)
    }

    @Test
    fun `toggle during Undo settles the pending Ask first and turns circling on for the next`() {
        val events = mutableListOf<String>()
        ask.toggle()
        ask.down(page, PagePoint(10f, 10f))
        ask.up { _, _, _ -> { events.add("sent-first") } }
        ask.toggle()
        assertEquals(listOf("sent-first"), events)
        assertTrue(ask.isActive)
        assertFalse(ask.isPending)
    }

    @Test
    fun `settle sends once and ignores later calls`() {
        ask.toggle()
        ask.down(page, PagePoint(10f, 10f))
        ask.up { _, _, _ -> { sentCount++ } }
        ask.settle()
        ask.settle()
        assertEquals(1, sentCount)
        assertFalse(ask.isPending)
    }

    @Test
    fun `AskCircling is inactive while its Pane cannot send even when circling is on`() {
        var held = false
        val circling = AskCircling<AskTarget>(ask, enabled = { held })
        ask.toggle()
        assertTrue(ask.isActive)
        assertFalse(circling.isActive)
        held = true
        assertTrue(circling.isActive)
    }

    @Test
    fun `circleAskOf shares one state per Document path`() {
        val path = "/tmp/circle-ask-test-${System.nanoTime()}.pdf"
        val first = circleAskOf(path)
        val second = circleAskOf(path)
        first.toggle()
        assertTrue(second.isActive)
        first.turnOff()
    }
}
