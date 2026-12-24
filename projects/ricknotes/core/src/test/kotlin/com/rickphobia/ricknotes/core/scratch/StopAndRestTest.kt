package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.session.FakeClock
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StopAndRestTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Week 1.pdf").toPath() }
    private val clock = FakeClock().apply { advance(1_000) }
    private val sent by lazy { temp.root.resolve("Week 1.pdf.scratch/sent") }

    private fun open() = ScratchPad.open(pdf, clock)

    private fun written() =
        open().apply {
            newQuestion()
            val points = listOf(StrokePoint(10f, 20f, 0.5f, 0))
            add(1, Stroke(StrokeId("working"), PageId.ofPdfPage(0), Tool.PEN, -1, 2f, 1L, points))
        }

    private fun marker(name: String) = File(sent, name).readText()

    private fun posted(send: InstantSend.(ReceiverAddress) -> Unit): String {
        val bodies = mutableListOf<String>()
        val sends =
            InstantSend({ _, body ->
                bodies.add(body.decodeToString())
                200
            }, {})
        sends.send(checkNotNull(ReceiverAddress.parse("https://example.test")))
        return bodies.single()
    }

    @Test
    fun `a Stop follows the unfinished writing and names it`() {
        val pad = written()
        pad.send(1, ScratchSend.UNFINISHED) {}
        pad.signal(STOP, 1, GoOn.SENT_FIRST) {}
        clock.advance(0)
        val height = ScratchPad.START_HEIGHT_PT
        assertEquals(
            """{"questionId":1,"heightPt":$height,"timestamp":1000,"kind":"done","unfinished":true}""",
            marker("1-1000.json"),
        )
        assertEquals("""{"kind":"stop","timestamp":1001,"questionId":1,"after":1000}""", marker("stop-1001.json"))
        assertEquals(ScratchSend.UNFINISHED, ScratchStore(pdf).sentChoice(1, 1000))
    }

    @Test
    fun `what a Stop sent is no answer, also after a restart, and a Done can follow`() {
        val pad = written()
        pad.send(1, ScratchSend.UNFINISHED) {}
        clock.advance(0)
        assertTrue(pad.hasUnsentWriting(1))
        assertTrue(pad.sent.isEmpty())
        assertTrue("after a restart", open().hasUnsentWriting(1))
        pad.send(1, ScratchSend.SURE) {}
        clock.advance(0)
        assertFalse(pad.hasUnsentWriting(1))
        assertFalse(open().hasUnsentWriting(1))
    }

    @Test
    fun `a Stop with nothing unsent names a tap made just before, but no older one`() {
        val pad = written()
        val after = mutableListOf<Long?>()
        pad.send(1, ScratchSend.STUCK) {}
        pad.signal(STOP, 1, GoOn.DIRECTLY) { after.add(it.getOrThrow().after) }
        clock.advance(ScratchSaves.SEND_IS_RECENT_MS)
        pad.signal(STOP, null, GoOn.DIRECTLY) { after.add(it.getOrThrow().after) }
        clock.advance(0)
        assertEquals(listOf(1000L, null), after)
    }

    @Test
    fun `Rest and Back carry what the contract names and nothing else`() {
        val store = ScratchStore(pdf)
        val rest = SentSignal(REST, null, null, 5, 15)
        val back = SentSignal(BACK, null, 5, 9)
        listOf(rest, back).forEach(store::send)
        assertEquals("""{"kind":"rest","timestamp":5,"minutes":15}""", marker("rest-5.json"))
        assertEquals("""{"kind":"back","timestamp":9,"after":5}""", marker("back-9.json"))
        assertEquals(
            """{"v":1,"document":"a/n.pdf","kind":"rest","timestamp":5,"minutes":15}""",
            posted { deliver(it, "a/n.pdf", rest) },
        )
        assertEquals(
            """{"v":1,"document":"a/n.pdf","kind":"back","timestamp":9,"after":5}""",
            posted { deliver(it, "a/n.pdf", back) },
        )
    }

    @Test
    fun `only an unfinished Send says so`() {
        val question = Question(3, 842f, emptyList())
        for (choice in ScratchSend.entries) {
            val body = posted { to -> deliver(to, "n.pdf", SentQuestion(question, choice, 5)) { byteArrayOf(1) } }
            assertEquals("$choice", choice == ScratchSend.UNFINISHED, "\"unfinished\":true" in body)
            assertEquals("$choice", choice == ScratchSend.UNFINISHED, "unfinished" in body)
        }
    }

    @Test
    fun `what the receiver can is read from its answer, and nothing odd breaks it`() {
        fun can(part: String) = decodeNewItems("""{"v":1,"next":1,"items":[]$part}""".encodeToByteArray()) {}.can
        assertEquals(setOf("stop", "rest", "back"), can(""","can":["stop","rest","back"]"""))
        for (older in listOf("", ""","can":null""", ""","can":"stop"""", ""","can":[]""")) {
            assertEquals(older, emptySet<String>(), can(older))
        }
        assertEquals(setOf("stop"), can(""","can":[{"a":1},"stop",null]"""))
    }

    @Test
    fun `a break goes by its times, over a stopped app and a clock put back`() {
        val stored = mutableMapOf<String, String>()
        val rest = Rest("a/n.pdf", "/s/a/n.pdf", 1_000, 5)
        assertNull(Rest.load(SettingsSource(stored::get)))
        Rest.save(SettingsStore(stored::set), rest)
        assertEquals(rest, Rest.load(SettingsSource(stored::get)))
        assertEquals(301_000L, rest.endMs)
        assertEquals(1L, rest.leftMs(300_999))
        assertFalse(rest.isOver(300_999))
        assertTrue(rest.isOver(301_000))
        assertEquals("an hour late", 0L, rest.leftMs(3_901_000))
        assertEquals("the clock was put back", 300_000L, rest.leftMs(0))
        Rest.save(SettingsStore(stored::set), null)
        assertNull(Rest.load(SettingsSource(stored::get)))
        stored.replaceAll { _, _ -> "{" }
        assertNull(Rest.load(SettingsSource(stored::get)))
    }

    @Test
    fun `an end nobody could ring for rings up to ten minutes late, once`() {
        val rest = Rest("a/n.pdf", "/s/a/n.pdf", 0, 5)
        assertTrue(rest.ringsLate(rest.endMs + 600_000))
        assertFalse(rest.ringsLate(rest.endMs + 600_001))
        assertFalse(rest.copy(hasRung = true).ringsLate(rest.endMs))
    }
}
