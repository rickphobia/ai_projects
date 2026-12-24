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
import java.io.IOException

class NextTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Tutorial 3.pdf").toPath() }
    private val clock = FakeClock().apply { advance(1_000) }
    private val sent by lazy { temp.root.resolve("Tutorial 3.pdf.scratch/sent") }
    private val results = mutableListOf<Result<SentSignal>>()

    private fun open() = ScratchPad.open(pdf, clock)

    private fun ScratchPad.write(
        id: Int,
        stroke: String,
    ) = add(
        id,
        Stroke(StrokeId(stroke), PageId.ofPdfPage(0), Tool.PEN, -1, 2f, 1L, listOf(StrokePoint(10f, 20f, 0.5f, 0))),
    )

    private fun ScratchPad.next(
        id: Int?,
        how: GoOn = GoOn.DIRECTLY,
    ) = signal(NEXT, id, how) { results.add(it) }

    private fun names() = sent.list().orEmpty().sorted()

    private fun marker(name: String) = File(sent, name).readText()

    @Test
    fun `a Next needs no Question and no pad folder`() {
        open().next(null)
        clock.advance(0)
        assertEquals(listOf("next-1000.json"), names())
        assertEquals("""{"kind":"next","timestamp":1000}""", marker("next-1000.json"))
        assertTrue("no Question was made", ScratchStore(pdf).questions().isEmpty())
        assertEquals(1000L, results.single().getOrThrow().timestamp)
    }

    @Test
    fun `after a Send its marker comes second and names that Send`() {
        val pad = open()
        pad.write(pad.newQuestion(), "working")
        pad.send(1, ScratchSend.SURE) { assertEquals(listOf("1-1000.json"), names()) }
        pad.next(1, GoOn.SENT_FIRST)
        clock.advance(0)
        assertEquals(listOf("1-1000.json", "next-1001.json"), names())
        assertEquals("""{"kind":"next","timestamp":1001,"questionId":1,"after":1000}""", marker("next-1001.json"))
    }

    @Test
    fun `an answer that couldn't be sent isn't skipped`() {
        val pad = open()
        pad.write(pad.newQuestion(), "working")
        sent.parentFile!!.mkdirs()
        assertTrue(sent.createNewFile())
        pad.send(1, ScratchSend.SURE) {}
        pad.next(1, GoOn.SENT_FIRST)
        clock.advance(0)
        assertTrue(results.single().exceptionOrNull() is AnswerNotSent)
        assertTrue("so it is asked about again", pad.hasUnsentWriting(1))
        assertTrue(sent.delete())
        pad.send(1, ScratchSend.SURE) {}
        pad.next(1, GoOn.SENT_FIRST)
        clock.advance(0)
        assertEquals(2, names().size)
        assertFalse(pad.hasUnsentWriting(1))
    }

    @Test
    fun `right after Done it names that Send too, but not when skipping or minutes later`() {
        val pad = open()
        pad.write(pad.newQuestion(), "working")
        pad.send(1, ScratchSend.SURE) {}
        pad.next(1)
        pad.next(1, GoOn.SKIPPED)
        clock.advance(ScratchSaves.SEND_IS_RECENT_MS)
        pad.next(1)
        clock.advance(0)
        assertEquals(listOf(1000L, null, null), results.map { it.getOrThrow().after })
    }

    @Test
    fun `a marker that can't be written is reported`() {
        val pad = open()
        sent.parentFile!!.mkdirs()
        assertTrue(sent.createNewFile())
        pad.next(null)
        clock.advance(0)
        assertTrue(results.single().exceptionOrNull() is IOException)
    }

    @Test
    fun `unsent writing is ink the last Send didn't have`() {
        val pad = open()
        pad.newQuestion()
        assertFalse("a blank page", pad.hasUnsentWriting(1))
        pad.write(1, "one")
        assertTrue(pad.hasUnsentWriting(1))
        pad.send(1, ScratchSend.SURE) {}
        assertFalse(pad.hasUnsentWriting(1))
        pad.write(1, "two")
        assertTrue(pad.hasUnsentWriting(1))
        pad.erase(1, setOf(StrokeId("two")))
        assertFalse("only what was sent is left", pad.hasUnsentWriting(1))
        assertEquals(setOf(1), pad.kept)
    }

    @Test
    fun `after a restart, killed right behind the Send, nothing is asked twice and no ink is lost`() {
        open().run {
            write(newQuestion(), "working")
            send(1, ScratchSend.SURE) {}
            clock.advance(0)
        }
        val pad = open()
        assertFalse(pad.hasUnsentWriting(1))
        assertEquals(1, pad.question(1).strokes.size)
        pad.next(1)
        clock.advance(0)
        assertEquals(2, names().size)
    }

    @Test
    fun `a Next marker makes no Question count as sent`() {
        open().run {
            write(newQuestion(), "working")
            saveNow()
            next(1, GoOn.SKIPPED)
            clock.advance(0)
        }
        assertTrue(open().hasUnsentWriting(1))
    }
}
