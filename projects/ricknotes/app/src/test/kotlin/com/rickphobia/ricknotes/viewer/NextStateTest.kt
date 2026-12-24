package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.scratch.InstantSend
import com.rickphobia.ricknotes.core.scratch.NEXT
import com.rickphobia.ricknotes.core.scratch.NextPause
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.scratch.SendPost
import com.rickphobia.ricknotes.core.scratch.Waiting
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

internal class NextStateTest : AskedStateSetup() {
    private val sent get() = File(temp.root, "Week 1.pdf.scratch/sent")
    private val posted = mutableListOf<String>()
    private val line by lazy { waitingFor(File(temp.root, "Week 1.pdf"), File(temp.root, "private")) { NOW } }
    private var tapped = 0
    private var uptimeMs = 0L
    private val taps = NextTaps { uptimeMs }

    // The posts' threads: each runs when the test says so.
    private val threads = ArrayDeque<Runnable>()

    private fun Opened.next(
        receiver: Boolean = true,
        taps: NextTaps = this@NextStateTest.taps,
        order: PostOrder = PostOrder(),
        answer: (String) -> Int = { 200 },
    ) = NextState(panel, sender(receiver, order, answer), taps)

    private fun sender(
        receiver: Boolean = true,
        order: PostOrder = PostOrder(),
        answer: (String) -> Int = { 200 },
    ): QuestionSender {
        val post =
            SendPost { _, body ->
                val kind = if ("\"kind\":\"next\"" in body.decodeToString()) "next" else "send"
                posted.add(kind)
                answer(kind)
            }
        val address = checkNotNull(ReceiverAddress.parse("https://example.test"))
        val route =
            InstantRoute(address, InstantSend(post) {}, threads::add, order) { byteArrayOf(1) }.takeIf { receiver }
        return QuestionSender("Week 1.pdf", route, line) { tapped++ }
    }

    private fun markers() = sent.list().orEmpty().sorted()

    @Test
    fun `two quick taps are one Next, on either side`() =
        open {
            val next = next()
            assertTrue(next.goOn())
            assertFalse(next.goOn())
            panel.open()
            assertFalse("the same button on the other side", next.goOn())
            threads.removeFirst().run()
            assertEquals(listOf("next-$NOW.json") to listOf("next"), markers() to posted)
            assertEquals(1, tapped)
            uptimeMs = NextPause.OFF_MS
            assertTrue(next.goOn())
        }

    @Test
    fun `it asks only about unsent writing on the Question showing`() =
        open {
            val next = next()
            pad.write(1)
            assertFalse("notes are no answer", next.asksFirst())
            panel.open()
            assertTrue(next.asksFirst())
            pad.send(1, ScratchSend.STUCK) {}
            assertFalse(next.asksFirst())
        }

    @Test
    fun `Send it posts the Next only once the Send has ended, however it ended`() {
        for (answer in listOf({ 200 }, { 500 }, { throw IOException("hung, then nothing") })) {
            sent.deleteRecursively()
            posted.clear()
            uptimeMs += NextPause.OFF_MS
            open {
                panel.open()
                panel.startQuestion()
                val id = panel.selected
                pad.write(id)
                next { if (it == "send") answer() else 200 }.sendFirst(ScratchSend.SURE)
                assertEquals(listOf("$id-$NOW.json", "next-${NOW + 1}.json"), markers())
                assertTrue("\"after\":$NOW" in File(sent, markers().last()).readText())
                assertEquals("only the Send is on its way", 1, threads.size)
                assertTrue(taps.isOff)
                threads.removeFirst().run()
                threads.removeFirst().run()
                assertEquals(listOf("send", "next"), posted)
                assertEquals(NEXT to Waiting.SENT, line.line?.run { tap.kind to says })
            }
        }
    }

    @Test
    fun `a turned screen makes the button anew, and a second tap still doesn't count`() =
        open {
            val path = "a turned screen.pdf"
            assertTrue(next(taps = nextTapsOf(path)).goOn())
            assertFalse(next(taps = nextTapsOf(path)).goOn())
            assertTrue("another Document", next(taps = nextTapsOf("another.pdf")).goOn())
        }

    @Test
    fun `Done and then Next by hand keep that order too, from another panel as well`() =
        open {
            panel.open()
            pad.write(1)
            sender(order = postOrder).send(pad, 1, ScratchSend.SURE)
            assertTrue(next(order = postOrder).goOn())
            assertEquals("the Send still hangs", 1, threads.size)
            threads.removeFirst().run()
            threads.removeFirst().run()
            assertEquals(listOf("send", "next"), posted)
        }

    @Test
    fun `a Next waits for every Send before it`() {
        val order = PostOrder()
        val ran = mutableListOf<String>()
        order.send(threads::add) { ran.add("send") }
        order.send(threads::add) { ran.add("stuck") }
        order.afterSends(threads::add) { ran.add("next") }
        assertEquals(2, threads.size)
        threads.removeLast().run()
        assertEquals("one Send still hangs", 1, threads.size)
        threads.removeFirst().run()
        threads.removeFirst().run()
        assertEquals(listOf("stuck", "send", "next"), ran)
    }

    @Test
    fun `an answer that couldn't be sent stays, and Next can be tapped again at once`() =
        open {
            panel.open()
            pad.write(1)
            sent.parentFile?.mkdirs()
            sent.writeText("in the way")
            val next = next()
            assertTrue(next.sendFirst(ScratchSend.SURE))
            assertTrue(threads.isEmpty())
            assertEquals("one line, about the Question", 1 to 0, line.line?.run { questionId to more })
            assertTrue(next.asksFirst())
            assertFalse(taps.isOff)
        }

    @Test
    fun `the line says how it went`() =
        open {
            next(receiver = false).goOn()
            assertTrue(threads.isEmpty())
            assertEquals(Waiting.SAVED, line.says)
            uptimeMs += NextPause.OFF_MS
            next { 400 }.goOn()
            threads.removeFirst().run()
            assertEquals(Waiting.BY_SYNC, line.says)
            assertFalse(File(temp.root, "Week 1.pdf.scratch/1.json").exists())
        }

    @Test
    fun `it names the Question only while one with a number of its own shows`() =
        open {
            val next = next(receiver = false)
            panel.open()
            next.goOn()
            pad.write(1)
            uptimeMs += NextPause.OFF_MS
            next.skip()
            panel.fold()
            uptimeMs += NextPause.OFF_MS
            next.goOn()
            assertEquals(listOf(false, true, false), markers().map { "questionId" in File(sent, it).readText() })
            assertFalse(markers().any { "after" in File(sent, it).readText() })
        }
}
