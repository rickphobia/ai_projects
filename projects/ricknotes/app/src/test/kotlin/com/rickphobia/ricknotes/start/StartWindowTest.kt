package com.rickphobia.ricknotes.start

import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.LastStart
import com.rickphobia.ricknotes.core.scratch.ReceiverAnswer
import com.rickphobia.ricknotes.core.scratch.StartsChoices
import com.rickphobia.ricknotes.core.scratch.StartsReceiver
import com.rickphobia.ricknotes.core.scratch.TapState
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class StartWindowTest {
    private object Settings : SettingsSource, SettingsStore {
        val stored = mutableMapOf<String, String>()

        override fun read(key: String): String? = stored[key]

        override fun write(
            key: String,
            value: String,
        ) {
            stored[key] = value
        }
    }

    private var status = 200
    private var ids = listOf("1", "2")
    private val courseOf = mutableMapOf<String, String>()
    private var isAway = false
    private var last: SentStart? = null
    private var now = 1_000_000L
    private val posts = mutableListOf<String>()
    private val told = mutableListOf<Int>()
    private val waiting = mutableListOf<Runnable>()
    private val receiver =
        object : StartsReceiver {
            override fun get(address: ReceiverAddress): ReceiverAnswer {
                if (isAway) throw IOException()
                val queue =
                    ids.joinToString(
                        ",",
                    ) { """{"id":"$it","title":"T$it","course":"${courseOf[it] ?: "a/x"}"}""" }
                return ReceiverAnswer(status, """{"v":1,"queue":[$queue]}""".encodeToByteArray())
            }

            override fun post(
                address: ReceiverAddress,
                body: ByteArray,
            ): Int {
                posts.add(body.decodeToString())
                if (isAway) throw IOException()
                return status
            }
        }

    init {
        Settings.stored.clear()
    }

    private val window =
        StartWindow(
            StartWindowParts(
                address = { ReceiverAddress.parse("https://example.test") },
                choices = StartsChoices(Settings, receiver, { now }) {},
                last = { last },
                threads = WindowThreads(waiting::add, Runnable::run),
                tell = told::add,
                nowMs = { now },
            ),
        )

    private fun runAll() {
        while (waiting.isNotEmpty()) waiting.removeAt(0).run()
    }

    private fun open() {
        window.open()
        runAll()
        now += SteadyList.SETTLED_AFTER_MS
    }

    private fun shown() = window.list.queue.map { it.id }

    @Test
    fun `the kept list shows at once, and the new one only when nothing touches the window`() {
        open()
        window.close()
        ids = listOf("1", "2", "3")
        window.open()
        assertEquals(listOf("1", "2"), shown())
        window.steady.touched(true)
        runAll()
        assertEquals("not under his finger", listOf("1", "2"), shown())
        assertTrue(window.steady.takesTaps)
        window.steady.touched(false)
        assertEquals(listOf("1", "2", "3"), shown())
        assertFalse("it has just changed", window.steady.takesTaps)
        now += SteadyList.SETTLED_AFTER_MS
        assertTrue(window.steady.takesTaps)
    }

    @Test
    fun `his course comes first once it is known, but never under his finger`() {
        courseOf["2"] = "a/y"
        open()
        window.steady.touched(true)
        window.steady.startWith("a/y")
        assertEquals("not under his finger", listOf("1", "2"), shown())
        assertTrue(window.steady.takesTaps)
        ids = listOf("1", "2", "3")
        window.steady.touched(false)
        assertEquals(listOf("2", "1"), shown())
        assertFalse("it has just changed", window.steady.takesTaps)
        now += SteadyList.SETTLED_AFTER_MS

        window.open()
        assertEquals("the same order at the next opening", listOf("2", "1"), shown())
        window.steady.startWith("a/y")
        assertTrue("nothing moved", window.steady.takesTaps)
        runAll()
        assertEquals("a new list too", listOf("2", "1", "3"), shown())
    }

    @Test
    fun `each answer has its note, and an older receiver is asked again at each opening`() {
        isAway = true
        open()
        assertEquals(StartNote(R.string.start_note_unreachable), window.note)
        assertNull("so no text box yet", window.steady.shown)
        isAway = false
        status = 404
        open()
        assertEquals(true, window.steady.shown?.isOlder)
        status = 200
        open()
        assertEquals(false, window.steady.shown?.isOlder)
        assertNull(window.note)
        val at = window.steady.shown?.atMs
        isAway = true
        open()
        assertEquals(StartNote(R.string.start_note_old, at), window.note)
        isAway = false
        status = 403
        open()
        assertEquals(StartNote(R.string.start_note_not_allowed), window.note)
    }

    @Test
    fun `an entry is taken off once Undo is over, and Undo sends nothing`() {
        open()
        window.takenOff.takeOff("1")
        window.takenOff.undo("1")
        window.settle()
        runAll()
        assertEquals(emptyList<String>(), posts)
        window.takenOff.takeOff("1")
        assertEquals("its place stays", listOf("1", "2"), shown())
        window.settle()
        assertEquals(listOf("2"), shown())
        runAll()
        assertEquals(listOf("""{"v":1,"do":"remove","id":"1"}"""), posts)
    }

    @Test
    fun `an entry that is leaving stays hidden in a new list, and comes back when it couldn't be taken off`() {
        open()
        window.takenOff.takeOff("1")
        window.close()
        window.close()
        assertEquals("told once", 1, waiting.size)
        isAway = true
        runAll()
        assertEquals(listOf(R.string.start_not_taken_off), told)
        isAway = false
        open()
        assertEquals(listOf("1", "2"), shown())
        window.takenOff.takeOff("1")
        window.settle()
        // The receiver made this list before it heard of it.
        window.add(StartWish("a/x", words = "w", forQueue = true))
        runAll()
        assertEquals("2", shown().first())
        assertEquals("and the new one", 2, shown().size)
    }

    @Test
    fun `typed words are kept until the receiver has them`() {
        window.open()
        window.type("nodal\nanalysis ")
        window.close()
        open()
        assertEquals("nodal analysis ", window.typed)
        isAway = true
        window.add(StartWish("a/x", words = "nodal analysis", forQueue = true))
        runAll()
        assertEquals(StartNote(R.string.start_not_added), window.note)
        assertEquals("nodal analysis ", window.typed)
        isAway = false
        window.add(StartWish("a/x", words = "nodal analysis", forQueue = true))
        runAll()
        assertEquals(StartNote(R.string.start_added), window.note)
        assertEquals("", window.typed)
    }

    @Test
    fun `a Start asks first while one is on its way, and two taps are one`() {
        open()
        val on = LastStart("a/x/n.pdf", "a/x", now)
        last = SentStart(on, TapState.RECEIVED)
        window.choose(StartWish("a/x"))
        window.choose(StartWish("a/x", words = "w"))
        assertEquals(1, waiting.size)
        runAll()
        assertEquals(StartWish("a/x", again = on), window.wish)
        window.wish = null
        last = SentStart(on, null)
        window.choose(StartWish("a/x"))
        runAll()
        assertEquals("answered", StartWish("a/x"), window.wish)
        window.wish = null
        last = SentStart(on, TapState.RECEIVED)
        window.choose(StartWish("a/x", words = "w", forQueue = true))
        runAll()
        assertNull("never for the queue", window.wish?.again)
        window.wish = null
        window.choose(StartWish("a/x"))
        window.close()
        runAll()
        assertNull("closed before it could go", window.wish)
    }

    @Test
    fun `from the home screen the list is asked for first`() {
        val wish = StartWish("a/x", about = "a/x/a.pdf", forQueue = true)
        status = 404
        window.choose(wish)
        runAll()
        assertEquals(listOf(R.string.start_no_queue), told)
        Settings.stored.clear()
        status = 200
        window.choose(wish)
        runAll()
        assertEquals(wish, window.wish)
        window.wish = null
        window.add(wish)
        runAll()
        assertEquals(R.string.start_added, told.last())
    }

    @Test
    fun `a full queue is said before anything is asked, and what was just taken off makes room`() {
        val wish = StartWish("a/x", words = "w", forQueue = true)
        ids = (1..50).map { "$it" }
        open()
        window.choose(wish)
        runAll()
        assertEquals(StartNote(R.string.start_queue_full), window.note)
        assertNull(window.wish)
        window.takenOff.takeOff("1")
        window.choose(wish)
        ids = ids - "1"
        runAll()
        assertEquals(listOf("""{"v":1,"do":"remove","id":"1"}"""), posts)
        assertEquals(wish, window.wish)
    }

    @Test
    fun `from the home screen a full queue is asked for again, as it may have room by now`() {
        val wish = StartWish("a/x", about = "a/x/a.pdf", forQueue = true)
        ids = (1..50).map { "$it" }
        open()
        window.close()
        window.choose(wish)
        runAll()
        assertEquals(listOf(R.string.start_queue_full), told)
        ids = ids - "1"
        window.choose(wish)
        runAll()
        assertEquals(wish, window.wish)
    }
}
