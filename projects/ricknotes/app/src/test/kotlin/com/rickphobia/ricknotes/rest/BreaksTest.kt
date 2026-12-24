package com.rickphobia.ricknotes.rest

import com.rickphobia.ricknotes.core.scratch.BACK
import com.rickphobia.ricknotes.core.scratch.REST
import com.rickphobia.ricknotes.core.scratch.Rest
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CompletableFuture

/** Settings that outlive the app, as on the tablet. */
internal class Stored :
    SettingsSource,
    SettingsStore {
    private val values = mutableMapOf<String, String>()

    override fun read(key: String) = values[key]

    override fun write(
        key: String,
        value: String,
    ) {
        values[key] = value
    }
}

/** Notes what a break asks of the bell and of the study chat, in order. */
internal class NotedBreaks(
    var nowMs: Long = 1_000,
    var kinds: Set<String> = setOf(REST, BACK),
) {
    val done = mutableListOf<String>()
    private val settings = Stored()
    private val bell =
        object : Bell {
            override fun set(rest: Rest) = note("set ${rest.endMs}")

            override fun ring(rest: Rest) = note("ring")

            override fun show(rest: Rest) = note("show")

            override fun cancel() = note("cancel")
        }
    private val teller =
        object : BreakTeller {
            override fun can(kind: String) = kind in kinds

            override fun began(rest: Rest) = note("told rest ${rest.minutes}")

            override fun back(
                rest: Rest,
                nowMs: Long,
            ): CompletableFuture<*> {
                note("told back $nowMs after ${rest.timestamp}")
                return CompletableFuture.completedFuture(Unit)
            }
        }

    private fun note(what: String) {
        done.add(what)
    }

    /** The app's, or after a kill or a restart the next one's. */
    fun start() = Breaks(settings, bell, teller, { nowMs }) {}
}

class BreaksTest {
    private val noted = NotedBreaks()
    private val breaks = noted.start()
    private val endMs = 1_000 + 5 * 60_000L

    private fun begin() = breaks.begin("a/n.pdf", "/s/a/n.pdf", 5)

    @Test
    fun `a break sets the bell and tells the study chat, and Back takes both back`() {
        begin()
        assertEquals(listOf("set $endMs", "told rest 5"), noted.done)
        noted.done.clear()
        noted.nowMs = 61_000
        breaks.back()
        assertEquals(listOf("cancel", "told back 61000 after 1000"), noted.done)
        assertNull(breaks.rest)
        breaks.rang(1_000)
        breaks.quiet(1_000)
        breaks.back()
        assertEquals("nothing rings or is told after it", 2, noted.done.size)
    }

    @Test
    fun `at its end it rings once, falls silent, and a Back an hour late still goes`() {
        begin()
        noted.done.clear()
        noted.nowMs = endMs
        assertFalse(breaks.isRunning)
        breaks.rang(1_000)
        breaks.quiet(1_000)
        noted.nowMs = endMs + 3_600_000
        breaks.back()
        assertEquals(listOf("ring", "show", "cancel", "told back ${noted.nowMs} after 1000"), noted.done)
    }

    @Test
    fun `the alarm of a break that ended never rings for the next one`() {
        begin()
        breaks.back()
        noted.nowMs = 2_000
        begin()
        noted.done.clear()
        breaks.rang(1_000)
        breaks.back(1_000)
        assertTrue(noted.done.isEmpty())
        breaks.back(2_000)
        assertNull("the notification's own break", breaks.rest)
    }

    @Test
    fun `another tap ends it without a Back`() {
        begin()
        noted.done.clear()
        breaks.end()
        assertEquals(listOf("cancel"), noted.done)
        breaks.end()
        assertEquals(1, noted.done.size)
    }

    @Test
    fun `an older receiver is told nothing, and the break counts all the same`() {
        noted.kinds = emptySet()
        begin()
        breaks.back()
        assertEquals(listOf("set $endMs", "cancel"), noted.done)
    }

    @Test
    fun `after a kill it goes on, and the chat that heard of the Rest hears of the Back`() {
        begin()
        noted.done.clear()
        noted.kinds = emptySet()
        noted.nowMs = 31_000
        val next = noted.start()
        assertTrue(next.isRunning)
        assertEquals(270_000L, next.rest?.leftMs(noted.nowMs))
        next.opened()
        next.back()
        assertEquals(listOf("set $endMs", "cancel", "told back 31000 after 1000"), noted.done)
    }

    @Test
    fun `after a restart it is set again, rings if it is at most ten minutes late, or else only shows`() {
        val expected = mapOf(endMs - 1 to "set $endMs", endMs + 600_000 to "set $endMs", endMs + 600_001 to "show")
        begin()
        for ((now, what) in expected) {
            noted.done.clear()
            noted.nowMs = now
            noted.start().restarted()
            assertEquals("${now - endMs} ms after the end", listOf(what), noted.done)
        }
        breaks.rang(1_000)
        noted.done.clear()
        noted.nowMs = endMs + 5_000
        noted.start().restarted()
        assertEquals("one that rang doesn't ring again", listOf("show"), noted.done)
    }

    @Test
    fun `opening the app during the ring doesn't start it anew`() {
        begin()
        noted.done.clear()
        noted.nowMs = endMs
        noted.start().opened()
        assertTrue(noted.done.isEmpty())
    }

    @Test
    fun `it follows its Document to another name`() {
        begin()
        breaks.moved("/s/b.pdf", "c.pdf", "/s/c.pdf")
        assertEquals("a/n.pdf", breaks.rest?.document)
        breaks.moved("/s/a/n.pdf", "a/m.pdf", "/s/a/m.pdf")
        assertEquals("a/m.pdf" to "/s/a/m.pdf", breaks.rest?.run { document to pdf })
        assertEquals(breaks.rest, noted.start().rest)
    }
}
