package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Paper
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
        PageAsk(
            PageId.ofPdfPage(2),
            3,
            PageRect(10f, 124f, 90f, 176f),
            widthPt = 400f,
            heightPt = 1_000f,
            circled = true,
        )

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
        timestampMs: Long? = null,
        draw: () -> ByteArray? = { byteArrayOf(1) },
    ) = PageToAsk(page, saveInk, draw, timestampMs)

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
            ).page(pad, toAsk(timestampMs = NOW - 500L))
            val ts = NOW - 500L
            assertEquals(listOf("ask-$ts.json"), sent.list()?.toList())
            assertTrue(posted.isEmpty())
            assertEquals(Waiting.SENDING, line.says)
            threads.removeFirst().run()
            assertTrue(
                "\"kind\":\"ask\"" in posted.single() &&
                    "\"circled\":true" in posted.single() &&
                    "\"png\":\"AQ==\"" in posted.single(),
            )
            assertEquals(Waiting.SENT, line.says)
            assertEquals(
                "all four sides with margin",
                listOf(PagePart(0f, 0.1f, 0.285f, 0.2f)),
                cuts,
            )
            assertEquals(1, tapped)
        }

    @Test
    fun `a Question goes the same way with its frozen box and time, and Next still asks about its writing`() =
        open {
            pad.write(1)
            val frozen = pad.question(1)
            val box = PageRect(40f, 100f, 200f, 220f)
            sender(route { 200 }).question(pad, frozen, box, liftedMs = NOW - 300L)
            val ts = NOW - 300L
            assertEquals(listOf("1-$ts.json"), sent.list()?.toList())
            threads.removeFirst().run()
            val body = posted.single()
            assertTrue("\"questionId\":1" in body && "\"kind\":\"ask\"" in body && "\"circled\":true" in body)
            assertEquals(
                listOf(
                    PagePart(
                        (40f - RED_MARK_MARGIN_PT) / Paper.WIDTH_PT,
                        (100f - RED_MARK_MARGIN_PT) / frozen.heightPt,
                        (200f + RED_MARK_MARGIN_PT) / Paper.WIDTH_PT,
                        (220f + RED_MARK_MARGIN_PT) / frozen.heightPt,
                    ),
                ),
                cuts,
            )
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
    fun `the four-sided part stays on the page and computes pixel crop bounds`() {
        assertEquals(PagePart.WHOLE, PagePart.of(null, 595f, 842f))
        assertEquals(PagePart.WHOLE, PagePart.of(PageRect(5f, 5f, 590f, 840f), 595f, 842f))
        val small = PagePart.of(PageRect(100f, 200f, 200f, 300f), 400f, 1_000f)
        assertEquals(PagePart(0.19f, 0.176f, 0.56f, 0.324f), small)
        assertEquals(PixelCrop(76, 176, 224, 324), cropBounds(400, 1_000, small))
    }
}
