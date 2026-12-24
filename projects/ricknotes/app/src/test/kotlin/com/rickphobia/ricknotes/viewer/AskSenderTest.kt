package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.scratch.Asks
import com.rickphobia.ricknotes.core.scratch.GoOn
import com.rickphobia.ricknotes.core.scratch.InstantSend
import com.rickphobia.ricknotes.core.scratch.NEXT
import com.rickphobia.ricknotes.core.scratch.PageAsk
import com.rickphobia.ricknotes.core.scratch.SendPost
import com.rickphobia.ricknotes.core.scratch.Waiting
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

internal class AskSenderTest : AskedStateSetup() {
    private val sent get() = File(temp.root, "Week 1.pdf.scratch/sent")
    private val asks by lazy { Asks(File(temp.root, "Week 1.pdf").toPath(), File(temp.root, "private").toPath()) }
    private val line by lazy { waitingFor(File(temp.root, "Week 1.pdf"), File(temp.root, "private")) { NOW } }
    private val posted = mutableListOf<String>()
    private val cuts = mutableListOf<PagePart>()
    private var tapped = 0

    // The send threads: each runs when the test says so.
    private val threads = ArrayDeque<Runnable>()
    private val page =
        PageAsk(PageId.ofPdfPage(2), 3, PageRect(10f, 124f, 90f, 176f), widthPt = 400f, heightPt = 1_000f)

    private fun route(answer: () -> Int): InstantRoute {
        val post =
            SendPost { _, body ->
                posted.add(body.decodeToString())
                answer()
            }
        val address = checkNotNull(ReceiverAddress.parse("https://example.test"))
        return InstantRoute(address, InstantSend(post) {}, threads::add) { error("the shelf draws") }
    }

    private fun sender(route: InstantRoute?): AskSender {
        val shelf =
            AskShelf(asks, threads::add, { byteArrayOf(1) }) { png, part ->
                cuts.add(part)
                png
            }
        return AskSender("Week 1.pdf", route, shelf, line) { tapped++ }
    }

    private fun toAsk(
        saveInk: () -> Boolean = { true },
        draw: () -> ByteArray? = { byteArrayOf(1) },
    ) = PageToAsk(page, saveInk, draw)

    @Test
    fun `a page goes marker first, then its picture to the panel, then one request`() =
        open {
            sender(
                route {
                    200.also {
                        assertEquals(
                            1L,
                            asks
                                .look()
                                .single()
                                .picture
                                ?.bytes,
                        )
                    }
                },
            ).page(pad, toAsk())
            assertEquals(listOf("ask-$NOW.json"), sent.list()?.toList())
            assertTrue(posted.isEmpty())
            assertEquals(Waiting.SENDING, line.says)
            threads.removeFirst().run()
            assertTrue("\"kind\":\"ask\"" in posted.single() && "\"png\":\"AQ==\"" in posted.single())
            assertEquals(Waiting.SENT, line.says)
            assertEquals("the box with its margin", listOf(PagePart(0.1f, 0.2f)), cuts)
            assertEquals(1, tapped)
        }

    @Test
    fun `a Question goes the same way, and Next still asks about its writing`() =
        open {
            pad.write(1)
            sender(route { 200 }).question(pad, 1)
            assertEquals(listOf("1-$NOW.json"), sent.list()?.toList())
            threads.removeFirst().run()
            assertTrue("\"questionId\":1" in posted.single() && "\"kind\":\"ask\"" in posted.single())
            assertEquals(1, asks.look().single().questionId)
            assertEquals(Waiting.SENT, line.says)
        }

    @Test
    fun `refused, unreachable, too big or not drawn, the marker stands and the line says so`() {
        val hangs = { throw IOException("nothing answers") }
        val ways =
            listOf(
                Triple({ 400 }, toAsk(), Waiting.BY_SYNC),
                Triple(hangs, toAsk(), Waiting.BY_SYNC),
                Triple({ 200 }, toAsk { throw IOException("the Tab closed") }, Waiting.BY_SYNC),
                Triple({ 200 }, toAsk { null }, Waiting.TOO_BIG),
            )
        for ((answer, asked, says) in ways) {
            sent.deleteRecursively()
            open {
                sender(route(answer)).page(pad, asked)
                threads.removeFirst().run()
                assertEquals(1, sent.list()?.size)
                assertEquals(says to 3, line.line?.run { this.says to pageNumber })
            }
        }
    }

    @Test
    fun `without a receiver the picture still reaches the panel`() =
        open {
            sender(route = null).page(pad, toAsk())
            assertEquals(Waiting.SAVED, line.says)
            threads.removeFirst().run()
            assertEquals(3 to 1L, asks.look().single().run { pageNumber to picture?.bytes })
        }

    @Test
    fun `ink that can't be saved is not asked about`() =
        open {
            sender(route { 200 }).page(pad, toAsk(saveInk = { false }))
            assertEquals(null, sent.list())
            assertTrue(threads.isEmpty())
            assertEquals(Waiting.NOT_SENT to 3, line.line?.run { says to pageNumber })
        }

    @Test
    fun `a Next right behind it waits for its request`() =
        open {
            val route = route { 200 }
            sender(route).page(pad, toAsk())
            route.order.afterSends(threads::add) { posted.add("next") }
            pad.signal(NEXT, null, GoOn.DIRECTLY) {}
            assertEquals("only the Ask is on its way", 1, threads.size)
            threads.removeFirst().run()
            threads.removeFirst().run()
            assertEquals("next", posted.last())
        }

    @Test
    fun `it is about the page in view written on last, or else the first with ink`() {
        fun stroke(ms: Long) =
            Stroke(StrokeId("$ms"), PageId("a"), Tool.PEN, -1, 2f, ms, listOf(StrokePoint(1f, 1f, 1f, 0)))
        val (a, b, c) = listOf(PageId("a"), PageId("b"), PageId("c"))
        val ink = mapOf(a to listOf(stroke(10)), b to listOf(stroke(5), stroke(20)), c to emptyList())

        fun about(
            sinceMs: Long,
            inView: List<PageId>,
        ) = pageToAsk(inView, sinceMs, ink::getValue)
        assertEquals(b, about(0, listOf(a, b, c)))
        assertEquals("nothing new", a, about(20, listOf(a, b, c)))
        assertEquals("the current one is blank", b, about(20, listOf(c, b)))
        assertEquals(null, about(0, listOf(c)))
        assertEquals(null, about(0, emptyList()))
    }

    @Test
    fun `the part to show stays on the page`() {
        assertEquals(PagePart(0f, 1f), PagePart.of(null, 842f))
        assertEquals(PagePart(0f, 1f), PagePart.of(PageRect(0f, 5f, 9f, 840f), 842f))
    }
}
