package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.session.FakeClock
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PageAskTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Notes.pdf").toPath() }
    private val clock = FakeClock().apply { advance(1_000) }
    private val folder by lazy { temp.root.resolve("Notes.pdf.scratch") }
    private val sent by lazy { File(folder, "sent") }
    private val pictures by lazy { temp.root.resolve("private/you-asked").toPath() }
    private val results = mutableListOf<Result<SentAsk>>()
    private val page = PageAsk(PageId("page-7"), 3, PageRect(10f, 20.5f, 110f, 80f), 842f, 595f)

    private fun ScratchPad.ask(
        page: PageAsk = this@PageAskTest.page,
        saveInk: () -> Boolean = { true },
    ) = askPage(page, saveInk) { results.add(it) }

    private fun open() = ScratchPad.open(pdf, clock)

    private fun names() = sent.list().orEmpty().sorted()

    @Test
    fun `the marker has the page, the box and its size, and needs no Question and no pad folder`() {
        open().ask()
        clock.advance(0)
        assertEquals(listOf("ask-1000.json"), names())
        val marker =
            """{"kind":"ask","timestamp":1000,"pageId":"page-7","pageNumber":3,""" +
                """"boxPt":[10.0,20.5,110.0,80.0],"pageSizePt":[842.0,595.0]}"""
        assertEquals(marker, File(sent, "ask-1000.json").readText())
        assertTrue("no Question was made", ScratchStore(pdf).questions().isEmpty())
    }

    @Test
    fun `without new ink there is no box`() {
        open().ask(page.copy(boxPt = null))
        clock.advance(0)
        assertFalse("boxPt" in File(sent, "ask-1000.json").readText())
    }

    @Test
    fun `the request has the marker's fields, the Document and the picture, and none of a Question's`() {
        val bodies = mutableListOf<String>()
        val sends =
            InstantSend({ _, body ->
                bodies.add(body.decodeToString())
                200
            }) {}
        val address = checkNotNull(ReceiverAddress.parse("https://example.test"))
        assertEquals(
            Delivery.DELIVERED,
            sends.deliver(address, "y1s1/circuit/Notes.pdf", SentAsk(page, 1000)) { byteArrayOf(1, 2, 3) },
        )
        val body =
            """{"v":1,"document":"y1s1/circuit/Notes.pdf","kind":"ask","timestamp":1000,"pageId":"page-7",""" +
                """"pageNumber":3,"boxPt":[10.0,20.5,110.0,80.0],"pageSizePt":[842.0,595.0],"png":"AQID"}"""
        assertEquals(body, bodies.single())
        val tooBig = ByteArray(InstantSend.MAX_BODY_BYTES)
        assertEquals(Delivery.TOO_BIG, sends.deliver(address, "Notes.pdf", SentAsk(page, 1000)) { tooBig })
        assertEquals(1, bodies.size)
    }

    @Test
    fun `the ink is saved before the marker, and without it there is none`() {
        val pad = open()
        pad.ask {
            assertEquals("no marker yet", emptyList<String>(), names())
            true
        }
        clock.advance(2_000)
        pad.ask { false }
        clock.advance(0)
        assertEquals(listOf("ask-1000.json"), names())
        assertTrue(results.last().exceptionOrNull() is PageNotSaved)
        assertEquals("the failed one doesn't move the next box", 1000L, pad.lastAskMs)
        pad.ask()
        clock.advance(0)
        assertEquals("a failed one is no double tap", 2, names().size)
    }

    @Test
    fun `a double tap asks once, but another page is another Ask`() {
        val pad = open()
        pad.ask()
        // By then the box is gone: its ink was asked about a moment ago.
        pad.ask(page.copy(boxPt = null))
        pad.ask(page.copy(pageId = PageId("page-8")))
        clock.advance(ScratchPad.DOUBLE_TAP_MS)
        pad.ask(page.copy(pageId = PageId("page-8")))
        clock.advance(0)
        assertEquals(listOf("ask-1000.json", "ask-1001.json", "ask-2000.json"), names())
    }

    @Test
    fun `it makes no Question count as sent, but a Next names it`() {
        val pad = open()
        pad.newQuestion()
        pad.add(1, stroke("working", 1L, 10f))
        pad.saveNow()
        pad.ask()
        var after: Long? = 0
        pad.signal(NEXT, null, GoOn.DIRECTLY) { after = it.getOrThrow().after }
        clock.advance(0)
        assertEquals(1000L, after)
        assertTrue(open().hasUnsentWriting(1))
    }

    @Test
    fun `the box holds the ink drawn since, cut to the page`() {
        val old = stroke("old", 100, 50f)
        val strokes = listOf(old, stroke("new", 101, 200f), stroke("over the edge", 300, 599f))
        assertEquals(PageRect(199f, 19f, 595f, 21f), askBox(strokes, 100, 595f, 842f))
        assertEquals(PageRect(49f, 19f, 51f, 21f), askBox(listOf(old), 0, 595f, 842f))
        assertNull(askBox(strokes, 300, 595f, 842f))
        assertNull(askBox(emptyList(), 0, 595f, 842f))
    }

    @Test
    fun `the list has the Asks of both kinds, oldest first, and no other marker`() {
        val pad = open()
        pad.newQuestion()
        pad.add(1, stroke("working", 1L, 10f))
        pad.send(1, ScratchSend.STUCK) {}
        pad.ask()
        pad.signal(NEXT, 1, GoOn.DIRECTLY) {}
        pad.send(1, ScratchSend.ASK) {}
        clock.advance(0)
        File(sent, "ask-5 (conflicted copy).json").writeText("{}")
        File(sent, "ask-7.json").writeText("half a mar")
        val problems = mutableListOf<String>()
        val asks = Asks(pdf, pictures) { file, _ -> problems.add("${file.fileName}") }
        val expected = listOf(Ask(1001, null, 3, null, null), Ask(1003, 1, null, null, null))
        assertEquals(expected, asks.look())
        assertEquals(expected, asks.look())
        assertEquals("told once", listOf("ask-7.json"), problems)
    }

    @Test
    fun `its picture shows, and only the newest ones are kept`() {
        assertEquals(emptyList<Ask>(), Asks(pdf, pictures).look())
        open().ask()
        clock.advance(0)
        val asks = Asks(pdf, pictures)
        asks.keep(1000, byteArrayOf(1))
        assertEquals(
            1L,
            asks
                .look()
                .single()
                .picture
                ?.bytes,
        )
        for (ms in 1..Asks.PICTURES_KEPT) asks.keep(1000L + ms, byteArrayOf(1))
        assertEquals(Asks.PICTURES_KEPT, pictures.toFile().list()?.size)
        assertNull("the oldest shows without", asks.look().single().picture)
    }

    @Test
    fun `an Ask has its place by time among the Lessons, and is never unread`() {
        val record = temp.root.resolve("private/ai-panel.json").toPath()
        val lessons = listOf(Lesson(900, null, null, "Before"), Lesson(1100, null, null, "The answer"))
        val asks = listOf(Ask(1000, null, 3, null, null))
        val seen = AiItems(record) { throw it }.list(lessons, emptyList(), asks = asks)
        assertEquals(listOf("900", "ask-1000", "1100"), seen.items.map { it.key })
        assertEquals(setOf("900", "1100"), seen.unread)
        assertEquals(1100L, seen.latestMs)
    }

    private fun stroke(
        id: String,
        drawnAtMs: Long,
        x: Float,
    ) = Stroke(
        StrokeId(id),
        PageId.ofPdfPage(0),
        Tool.PEN,
        -1,
        2f,
        drawnAtMs,
        listOf(StrokePoint(x, 20f, 0.5f, 0)),
    )
}
