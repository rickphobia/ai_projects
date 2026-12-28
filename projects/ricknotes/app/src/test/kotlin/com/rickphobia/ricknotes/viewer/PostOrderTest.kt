package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.scratch.Asks
import com.rickphobia.ricknotes.core.scratch.GoOn
import com.rickphobia.ricknotes.core.scratch.InstantSend
import com.rickphobia.ricknotes.core.scratch.ItemAbout
import com.rickphobia.ricknotes.core.scratch.ItemAsk
import com.rickphobia.ricknotes.core.scratch.PageAsk
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.scratch.SendPost
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

internal class PostOrderTest : AskedStateSetup() {
    private val asks by lazy { Asks(File(temp.root, "Week 1.pdf").toPath(), File(temp.root, "private").toPath()) }
    private val line by lazy { waitingFor(File(temp.root, "Week 1.pdf"), File(temp.root, "private")) { NOW } }
    private val posted = mutableListOf<String>()
    private val threads = ArrayDeque<Runnable>()
    private val page =
        PageAsk(
            PageId.ofPdfPage(2),
            3,
            PageRect(10f, 124f, 90f, 176f),
            widthPt = 400f,
            heightPt = 1_000f,
            circled = true,
        )

    private fun route(
        order: PostOrder,
        answer: (String) -> Int = { 200 },
    ): InstantRoute {
        val post =
            SendPost { _, body ->
                val kind = checkNotNull(Regex(""""kind":"(\w+)"""").find(body.decodeToString())).groupValues[1]
                posted.add(kind)
                answer(kind)
            }
        val address = checkNotNull(ReceiverAddress.parse("https://example.test"))
        return InstantRoute(address, InstantSend(post) {}, threads::add, order) { byteArrayOf(1) }
    }

    private fun senders(route: InstantRoute): Pair<AskSender, QuestionSender> {
        val shelf = AskShelf(asks, threads::add, { byteArrayOf(1) }) { png, _ -> png }
        val asker = AskSender("Week 1.pdf", route, shelf, line)
        val sender = QuestionSender("Week 1.pdf", route, line)
        return asker to sender
    }

    @Test
    fun `an Ask whose draw has not ended holds back Done and Stuck until it finishes`() =
        open {
            pad.write(1)
            val (asker, sender) = senders(route(PostOrder()))
            var drawEnded = false
            val pageToAsk =
                PageToAsk(
                    page,
                    saveInk = { true },
                    draw = {
                        drawEnded = true
                        byteArrayOf(1)
                    },
                )
            asker.page(pad, pageToAsk)
            sender.send(pad, 1, ScratchSend.SURE)
            sender.send(pad, 1, ScratchSend.STUCK)
            assertEquals("only the Ask is queued", 1, threads.size)
            assertEquals(false, drawEnded)
            assertTrue(posted.isEmpty())
            threads.removeFirst().run()
            assertTrue(drawEnded)
            assertEquals(listOf("ask"), posted)
            assertEquals("both Done and Stuck are now queued", 2, threads.size)
            threads.removeFirst().run()
            threads.removeFirst().run()
            assertEquals(listOf("ask", "done", "stuck"), posted)
        }

    @Test
    fun `a second Ask waits for the first Ask, and holds back a Done behind it`() =
        open {
            pad.write(1)
            val (asker, sender) = senders(route(PostOrder()))
            val pageToAsk = PageToAsk(page, saveInk = { true }, draw = { byteArrayOf(1) })
            asker.page(pad, pageToAsk)
            asker.question(pad, pad.question(1), PageRect(10f, 20f, 80f, 80f), NOW - 100L)
            sender.send(pad, 1, ScratchSend.SURE)
            assertEquals("only the first Ask is queued", 1, threads.size)
            threads.removeFirst().run()
            assertEquals(listOf("ask"), posted)
            assertEquals("only the second Ask is queued", 1, threads.size)
            threads.removeFirst().run()
            assertEquals(listOf("ask", "ask"), posted)
            assertEquals("the Done is now queued", 1, threads.size)
            threads.removeFirst().run()
            assertEquals(listOf("ask", "ask", "done"), posted)
        }

    @Test
    fun `an Ask that throws or fails to draw still lets a waiting Done go`() =
        open {
            val order = PostOrder()
            val ran = mutableListOf<String>()
            order.ask(threads::add) {
                ran.add("ask-boom")
                error("boom")
            }
            order.send(threads::add) { ran.add("done-after-boom") }
            assertEquals(1, threads.size)
            val thrown = runCatching { threads.removeFirst().run() }
            assertTrue(thrown.isFailure)
            assertEquals(1, threads.size)
            threads.removeFirst().run()
            assertEquals(listOf("ask-boom", "done-after-boom"), ran)

            pad.write(1)
            val (asker, sender) = senders(route(order) { 500 })
            val failingDraw = PageToAsk(page, saveInk = { true }, draw = { throw IOException("no draw") })
            asker.page(pad, failingDraw)
            sender.send(pad, 1, ScratchSend.SURE)
            assertEquals(1, threads.size)
            threads.removeFirst().run()
            assertEquals(1, threads.size)
            threads.removeFirst().run()
            assertEquals(listOf("done"), posted)
        }

    @Test
    fun `two Dones do not wait for each other`() =
        open {
            pad.write(1)
            panel.startQuestion()
            val second = panel.selected
            pad.write(second)
            val (_, sender) = senders(route(PostOrder()))
            sender.send(pad, 1, ScratchSend.SURE)
            sender.send(pad, second, ScratchSend.SURE)
            assertEquals(2, threads.size)
            threads.removeLast().run()
            threads.removeFirst().run()
            assertEquals(listOf("done", "done"), posted)
        }

    @Test
    fun `a Next behind an Ask and a Done goes last`() =
        open {
            pad.write(1)
            val (asker, sender) = senders(route(PostOrder()))
            val pageToAsk = PageToAsk(page, saveInk = { true }, draw = { byteArrayOf(1) })
            asker.page(pad, pageToAsk)
            sender.send(pad, 1, ScratchSend.SURE)
            sender.next(pad, null, GoOn.DIRECTLY) {}
            assertEquals("only the Ask is queued", 1, threads.size)
            threads.removeFirst().run()
            assertEquals(listOf("ask"), posted)
            assertEquals("only the Done is queued; Next waits for it", 1, threads.size)
            threads.removeFirst().run()
            assertEquals(listOf("ask", "done"), posted)
            assertEquals("the Next is now queued", 1, threads.size)
            threads.removeFirst().run()
            assertEquals(listOf("ask", "done", "next"), posted)
        }

    @Test
    fun `an Ask behind a Done under way goes at once`() =
        open {
            pad.write(1)
            val (asker, sender) = senders(route(PostOrder()))
            sender.send(pad, 1, ScratchSend.SURE)
            val pageToAsk = PageToAsk(page, saveInk = { true }, draw = { byteArrayOf(1) })
            asker.page(pad, pageToAsk)
            assertEquals("the Ask does not wait for the Done", 2, threads.size)
            threads.removeLast().run()
            threads.removeFirst().run()
            assertEquals(listOf("ask", "done"), posted)
        }

    @Test
    fun `a Question Ask and an item Ask also hold back a Done`() =
        open {
            pad.write(1)
            val (asker, sender) = senders(route(PostOrder()))
            asker.question(pad, pad.question(1), PageRect(10f, 20f, 80f, 80f), NOW - 200L)
            sender.send(pad, 1, ScratchSend.SURE)
            assertEquals(1, threads.size)
            threads.removeFirst().run()
            threads.removeFirst().run()
            assertEquals(listOf("ask", "done"), posted)

            posted.clear()
            panel.startQuestion()
            val second = panel.selected
            pad.write(second)
            val itemAsk = ItemAsk(ItemAbout(ItemAbout.LESSON, "100"), PageRect(0f, 0f, 10f, 10f), 100f, 100f)
            asker.item(pad, itemAsk, NOW - 100L) { byteArrayOf(1) }
            sender.send(pad, second, ScratchSend.SURE)
            assertEquals(1, threads.size)
            threads.removeFirst().run()
            threads.removeFirst().run()
            assertEquals(listOf("ask", "done"), posted)
        }

    @Test
    fun `Sends and Asks waiting behind an Ask are handed over in order`() {
        val order = PostOrder()
        val ran = mutableListOf<String>()
        order.ask(threads::add) { ran.add("ask") }
        order.send(threads::add) { ran.add("s1") }
        order.send(threads::add) { ran.add("s2") }
        order.send(threads::add) { ran.add("s3") }
        assertEquals(1, threads.size)
        threads.removeFirst().run()
        assertEquals(listOf("ask"), ran)
        assertEquals(3, threads.size)
        repeat(3) { threads.removeFirst().run() }
        assertEquals(listOf("ask", "s1", "s2", "s3"), ran)

        ran.clear()
        order.ask(threads::add) { ran.add("ask1") }
        order.send(threads::add) { ran.add("send1") }
        order.ask(threads::add) { ran.add("ask2") }
        order.send(threads::add) { ran.add("send2") }
        assertEquals(1, threads.size)
        threads.removeFirst().run()
        assertEquals(listOf("ask1"), ran)
        assertEquals(2, threads.size)
        threads.removeFirst().run()
        assertEquals(listOf("ask1", "send1"), ran)
        assertEquals(1, threads.size)
        threads.removeFirst().run()
        assertEquals(listOf("ask1", "send1", "ask2"), ran)
        assertEquals(1, threads.size)
        threads.removeFirst().run()
        assertEquals(listOf("ask1", "send1", "ask2", "send2"), ran)
    }
}
