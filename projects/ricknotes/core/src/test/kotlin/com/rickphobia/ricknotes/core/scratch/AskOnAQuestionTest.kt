package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.session.FakeClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AskOnAQuestionTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Tutorial 3.pdf").toPath() }
    private val clock = FakeClock().apply { advance(1_000) }
    private val pad by lazy { temp.root.resolve("Tutorial 3.pdf.scratch") }
    private val sent by lazy { File(pad, "sent") }

    private fun open() = ScratchPad.open(pdf, clock)

    private fun ScratchPad.write(stroke: String) =
        add(
            1,
            Stroke(StrokeId(stroke), PageId.ofPdfPage(0), Tool.PEN, -1, 2f, 1L, listOf(StrokePoint(10f, 20f, 0.5f, 0))),
        )

    private fun written() =
        open().apply {
            newQuestion()
            write("working")
        }

    private fun ScratchPad.press(choice: ScratchSend) = send(1, choice) { it.getOrThrow() }

    private fun names() = sent.list().orEmpty().sorted()

    private fun setTime(
        file: File,
        ms: Long,
    ) = assertTrue(file.setLastModified(ms))

    @Test
    fun `the marker is a Send's, of kind ask and without Confidence`() {
        written().press(ScratchSend.ASK)
        clock.advance(0)
        assertEquals(listOf("1-1000.json"), names())
        assertEquals(
            """{"questionId":1,"heightPt":842.0,"timestamp":1000,"kind":"ask"}""",
            File(sent, "1-1000.json").readText(),
        )
        assertTrue("the ink is on disk", "working" in File(pad, "1.json").readText())
        assertEquals(ScratchSend.ASK, ScratchStore(pdf).sentChoice(1, 1000))
    }

    @Test
    fun `an Ask is no answer, so Next still asks about the writing and the page doesn't count as sent`() {
        val pad = written()
        pad.press(ScratchSend.ASK)
        clock.advance(0)
        assertTrue(pad.hasUnsentWriting(1))
        assertEquals(emptySet<Int>(), pad.sent)
        assertEquals("its number is taken", setOf(1), pad.kept)
    }

    @Test
    fun `nor after a restart`() {
        written().press(ScratchSend.ASK)
        clock.advance(0)
        setTime(File(pad, "1.json"), 5_000)
        setTime(File(sent, "1-1000.json"), 6_000)
        assertTrue(open().hasUnsentWriting(1))
    }

    @Test
    fun `an Ask about an answer already sent leaves it sent, also after a restart`() {
        val before = written()
        before.press(ScratchSend.SURE)
        before.press(ScratchSend.ASK)
        clock.advance(0)
        assertFalse(before.hasUnsentWriting(1))
        assertEquals(setOf(1), before.sent)
        setTime(File(pad, "1.json"), 5_000)
        names().forEach { setTime(File(sent, it), 6_000) }
        assertEquals(setOf(1), open().sent)
    }

    @Test
    fun `ink written after Done and then asked about is still unsent after a restart`() {
        val before = written()
        before.press(ScratchSend.SURE)
        clock.advance(0)
        before.write("more")
        before.press(ScratchSend.ASK)
        clock.advance(0)
        setTime(File(sent, "1-1000.json"), 4_000)
        setTime(File(pad, "1.json"), 5_000)
        setTime(File(sent, "1-1001.json"), 6_000)
        assertTrue(open().hasUnsentWriting(1))
    }

    @Test
    fun `a double tap asks once, also right behind a Done`() {
        val pad = written()
        pad.press(ScratchSend.SURE)
        pad.press(ScratchSend.ASK)
        pad.press(ScratchSend.ASK)
        pad.press(ScratchSend.SURE)
        clock.advance(0)
        assertEquals(listOf("1-1000.json", "1-1001.json"), names())
    }

    @Test
    fun `a Next right behind an Ask names it, unless an answer came later or the writing is skipped`() {
        val pad = written()
        val after = mutableListOf<Long?>()
        pad.press(ScratchSend.ASK)
        pad.signal(NEXT, 1, GoOn.DIRECTLY) { after.add(it.getOrThrow().after) }
        pad.press(ScratchSend.SURE)
        pad.signal(NEXT, 1, GoOn.DIRECTLY) { after.add(it.getOrThrow().after) }
        pad.press(ScratchSend.ASK)
        pad.signal(NEXT, 1, GoOn.SKIPPED) { after.add(it.getOrThrow().after) }
        clock.advance(ScratchSaves.SEND_IS_RECENT_MS)
        pad.signal(NEXT, 1, GoOn.DIRECTLY) { after.add(it.getOrThrow().after) }
        clock.advance(0)
        assertEquals(listOf(1000L, 1002L, null, null), after)
    }
}
