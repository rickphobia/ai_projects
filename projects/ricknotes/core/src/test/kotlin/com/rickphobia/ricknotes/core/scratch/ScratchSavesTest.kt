package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.session.FakeClock
import com.rickphobia.ricknotes.core.session.SaveStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ScratchSavesTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Tutorial 3.pdf").toPath() }
    private val clock = FakeClock()
    private val folder get() = temp.root.resolve("Tutorial 3.pdf.scratch")

    private fun open() = ScratchPad.open(pdf, clock)

    private fun stroke(
        id: String,
        y: Float,
    ) = Stroke(StrokeId(id), PageId.ofPdfPage(0), Tool.PEN, -1, 2f, 1L, listOf(StrokePoint(10f, y, 0.5f, 0)))

    @Test
    fun `a queued fold save and a send preserve ink written after the tap`() {
        val pad = open()
        val id = pad.newQuestion()
        pad.add(id, stroke("working", 20f))
        clock.schedule(0, pad::saveNow)
        val atTap = pad.question(id)
        val sent = mutableListOf<Question>()
        pad.send(id, ScratchSend.FAIRLY_SURE) { result ->
            result.getOrThrow()
            sent.add(ScratchStore(pdf).questions().single())
        }
        pad.add(id, stroke("next", 50f))
        clock.advance(ScratchPad.SAVE_DELAY_MS)
        assertEquals(listOf(atTap), sent)
        assertEquals(pad.question(id), open().question(id))
    }

    @Test
    fun `failed send reports the write failure and an automatic save retry never sends`() {
        val pad = open()
        val id = pad.newQuestion()
        pad.add(id, stroke("before", 10f))
        pad.saveNow()
        val blocked = folder.resolve(".$id.json.tmp")
        assertTrue(blocked.mkdir())
        pad.add(id, stroke("working", 20f))
        val results = mutableListOf<Result<Unit>>()
        pad.send(id, ScratchSend.STUCK) { results.add(it.map {}) }
        clock.advance(0)
        assertTrue(results.single().exceptionOrNull() is java.io.IOException)
        assertFalse(folder.resolve("sent").exists())
        assertTrue(blocked.delete())
        clock.advance(ScratchPad.SAVE_DELAY_MS)
        assertEquals(listOf(pad.question(id)), ScratchStore(pdf).questions())
        assertFalse(folder.resolve("sent").exists())
    }

    @Test
    fun `a failed send can be sent again at once`() {
        val pad = open()
        val id = pad.newQuestion()
        pad.add(id, stroke("working", 20f))
        pad.saveNow()
        val sentFolder = folder.resolve("sent")
        assertTrue(sentFolder.createNewFile())
        val results = mutableListOf<Result<Unit>>()
        pad.send(id, ScratchSend.STUCK) { results.add(it.map {}) }
        clock.advance(0)
        assertTrue(results.single().exceptionOrNull() is SendMarkerFailed)
        assertTrue(sentFolder.delete())
        pad.send(id, ScratchSend.STUCK) { results.add(it.map {}) }
        clock.advance(0)
        assertEquals(Result.success(Unit), results.last())
        assertEquals(1, sentFolder.listFiles()!!.size)
    }

    @Test
    fun `a send whose completion throws stops neither the saves queued with it nor their retry`() {
        val pad = open()
        val sent = pad.newQuestion()
        pad.add(sent, stroke("sent", 10f))
        val blockedId = pad.newQuestion()
        pad.add(blockedId, stroke("blocked", 10f))
        val queued = pad.newQuestion()
        pad.add(queued, stroke("queued", 10f))
        val blocked = folder.resolve(".$blockedId.json.tmp")
        assertTrue(blocked.mkdirs())
        pad.send(sent, ScratchSend.STUCK) { error("the note failed") }
        pad.saveNow()
        assertEquals(listOf(sent, queued), ScratchStore(pdf).questions().map { it.id })
        assertEquals(SaveStatus.FAILED, pad.status)
        // The throw still reaches the save thread, which logs it.
        assertThrows(IllegalStateException::class.java) { clock.advance(0) }
        assertTrue(blocked.delete())
        clock.advance(ScratchPad.RETRY_DELAY_MS)
        assertEquals(listOf(sent, blockedId, queued), ScratchStore(pdf).questions().map { it.id })
        assertEquals(SaveStatus.SAVED, pad.status)
    }

    @Test
    fun `a double tap sends once and a later tap sends again`() {
        val pad = open()
        val id = pad.newQuestion()
        pad.add(id, stroke("working", 20f))
        val results = mutableListOf<Result<Unit>>()

        fun tap(choice: ScratchSend) = pad.send(id, choice) { results.add(it.map {}) }
        tap(ScratchSend.STUCK)
        clock.advance(200)
        tap(ScratchSend.STUCK)
        clock.advance(0)
        assertEquals(listOf(Result.success(Unit)), results)
        assertEquals(1, folder.resolve("sent").listFiles()!!.size)
        clock.advance(1_000)
        tap(ScratchSend.STUCK)
        clock.advance(0)
        assertEquals(2, folder.resolve("sent").listFiles()!!.size)
    }

    @Test
    fun `two sends in one millisecond both reach their own marker`() {
        val pad = open()
        val id = pad.newQuestion()
        pad.add(id, stroke("working", 20f))
        val results = mutableListOf<Result<Unit>>()
        clock.advance(100)
        pad.send(id, ScratchSend.SURE) { results.add(it.map {}) }
        pad.send(id, ScratchSend.STUCK) { results.add(it.map {}) }
        clock.advance(0)
        assertEquals(List(2) { Result.success(Unit) }, results)
        val store = ScratchStore(pdf)
        assertEquals(listOf(ScratchSend.SURE, ScratchSend.STUCK), listOf(100L, 101L).map { store.sentChoice(id, it) })
    }
}
