package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.session.FakeClock
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.SaveStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AskSaveOrderTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Tutorial 3.pdf").toPath() }
    private val clock = FakeClock()
    private val folder get() = temp.root.resolve("Tutorial 3.pdf.scratch")

    private fun open() = ScratchPad.open(pdf, clock)

    private fun stroke(
        id: String,
        y: Float,
    ) = Stroke(StrokeId(id), PageId.ofPdfPage(0), Tool.PEN, -1, 2f, 1L, listOf(StrokePoint(10f, y, 0.5f, 0)))

    private fun strokesOnDisk(id: Int = 1) =
        ScratchStore(pdf)
            .questions()
            .single { it.id == id }
            .strokes
            .map { it.id.value }

    @Test
    fun `a Done sent during saveNow never overwrites ink written after it`() {
        val pad = open()
        val id = pad.newQuestion()
        pad.add(id, stroke("s1", 10f))
        pad.add(id, stroke("s2", 20f))
        val pageAsk = PageAsk(PageId.ofPdfPage(0), 1, PageRect(0f, 0f, 10f, 10f), 595f, 842f, circled = true)
        pad.askPage(
            pageAsk,
            saveInk = {
                pad.add(id, stroke("s3", 30f))
                pad.send(id, ScratchSend.SURE) {}
                pad.add(id, stroke("s4", 40f))
                true
            },
            complete = {},
        )
        pad.saveNow()
        assertEquals(SaveStatus.PENDING, pad.status)
        clock.advance(ScratchPad.SAVE_DELAY_MS)
        assertEquals(SaveStatus.SAVED, pad.status)
        val onDisk = strokesOnDisk(id)
        assertEquals(listOf("s1", "s2", "s3", "s4"), onDisk)
    }

    @Test
    fun `a stroke written after an Ask saves during saveNow is saved on its own schedule`() {
        val pad = open()
        val id = pad.newQuestion()
        pad.add(id, stroke("s1", 10f))
        pad.add(id, stroke("s2", 20f))
        val frozen = pad.question(id)
        val pageAsk = PageAsk(PageId.ofPdfPage(0), 1, PageRect(0f, 0f, 10f, 10f), 595f, 842f, circled = true)
        pad.askQuestion(frozen, PageRect(10f, 20f, 110f, 80f), liftedMs = 1_000L) {}
        pad.askPage(
            pageAsk,
            saveInk = {
                pad.add(id, stroke("s3", 30f))
                true
            },
            complete = {},
        )
        pad.saveNow()
        assertEquals(SaveStatus.PENDING, pad.status)
        val beforeTimer = strokesOnDisk(id)
        assertEquals(listOf("s1", "s2"), beforeTimer)
        clock.advance(ScratchPad.SAVE_DELAY_MS)
        assertEquals(SaveStatus.SAVED, pad.status)
        val onDisk = strokesOnDisk(id)
        assertEquals(listOf("s1", "s2", "s3"), onDisk)
    }

    @Test
    fun `a failed Ask during saveNow still lets the batch save write the Question`() {
        val pad = open()
        val id = pad.newQuestion()
        pad.add(id, stroke("s1", 10f))
        pad.saveNow()
        val blocked = folder.resolve(".$id.json.tmp").also { assertTrue(it.mkdir()) }
        pad.add(id, stroke("s2", 20f))
        val frozen = pad.question(id)
        val results = mutableListOf<Result<SentQuestion>>()
        val pageAsk = PageAsk(PageId.ofPdfPage(0), 1, PageRect(0f, 0f, 10f, 10f), 595f, 842f, circled = true)
        pad.askQuestion(frozen, PageRect(10f, 20f, 110f, 80f), liftedMs = 1_000L) { results.add(it) }
        pad.askPage(pageAsk, saveInk = { blocked.delete() }, complete = {})
        pad.saveNow()
        assertTrue(results.single().exceptionOrNull() is java.io.IOException)
        assertEquals(SaveStatus.SAVED, pad.status)
        val onDisk = strokesOnDisk(id)
        assertEquals(listOf("s1", "s2"), onDisk)
    }

    @Test
    fun `Done and Ask queued in any order with strokes keep every stroke and end SAVED`() {
        val pad = open()
        val first = pad.newQuestion()
        pad.add(first, stroke("s1", 10f))
        pad.add(first, stroke("s2", 20f))
        pad.add(first, stroke("s3", 30f))
        pad.send(first, ScratchSend.SURE) {}
        pad.add(first, stroke("s4", 40f))
        pad.askQuestion(pad.question(first), PageRect(10f, 20f, 110f, 80f), liftedMs = 1_000L) {}
        clock.advance(ScratchPad.SAVE_DELAY_MS)
        assertEquals(listOf("s1", "s2", "s3", "s4"), strokesOnDisk(first))
        assertEquals(SaveStatus.SAVED, pad.status)

        val second = pad.newQuestion()
        pad.add(second, stroke("a1", 10f))
        pad.askQuestion(pad.question(second), PageRect(10f, 20f, 110f, 80f), liftedMs = 2_000L) {}
        pad.add(second, stroke("a2", 20f))
        pad.send(second, ScratchSend.SURE) {}
        clock.advance(ScratchPad.SAVE_DELAY_MS)
        assertEquals(listOf("a1", "a2"), strokesOnDisk(second))
        assertEquals(SaveStatus.SAVED, pad.status)

        val third = pad.newQuestion()
        pad.add(third, stroke("b1", 10f))
        pad.askQuestion(pad.question(third), PageRect(10f, 20f, 110f, 80f), liftedMs = 4_000L) {}
        pad.send(third, ScratchSend.SURE) {}
        pad.add(third, stroke("b2", 20f))
        clock.advance(ScratchPad.SAVE_DELAY_MS)
        assertEquals(listOf("b1", "b2"), strokesOnDisk(third))
        assertEquals(SaveStatus.SAVED, pad.status)
    }
}
