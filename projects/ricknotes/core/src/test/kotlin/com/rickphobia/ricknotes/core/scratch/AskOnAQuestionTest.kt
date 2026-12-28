package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.session.FakeClock
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.SaveStatus
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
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

    @Test
    fun `a circled Ask writes circled, boxPt and pageSizePt in marker and request, while Done stays unchanged`() {
        val openPad = written()
        val q = openPad.question(1)
        val box = PageRect(10f, 20f, 110f, 80f)
        val sentList = mutableListOf<SentQuestion>()
        openPad.askQuestion(q, box, liftedMs = 950L) { sentList.add(it.getOrThrow()) }
        openPad.send(1, ScratchSend.SURE) { sentList.add(it.getOrThrow()) }
        clock.advance(0)

        val askMarker =
            """{"questionId":1,"heightPt":842.0,"timestamp":950,"kind":"ask",""" +
                """"circled":true,"boxPt":[10.0,20.0,110.0,80.0],"pageSizePt":[${Paper.WIDTH_PT}.0,842.0]}"""
        assertEquals(askMarker, File(sent, "1-950.json").readText())
        assertEquals(ScratchSend.ASK, ScratchStore(pdf).sentChoice(1, 950))
        val doneMarker = """{"questionId":1,"heightPt":842.0,"timestamp":1000,"kind":"done","confidence":100}"""
        assertEquals(doneMarker, File(sent, "1-1000.json").readText())

        val bodies = mutableListOf<String>()
        val sends =
            InstantSend({ _, body ->
                bodies.add(body.decodeToString())
                200
            }) {}
        val address = checkNotNull(ReceiverAddress.parse("https://example.test"))
        sends.deliver(address, "Tutorial 3.pdf", sentList[0]) { byteArrayOf(1) }
        sends.deliver(address, "Tutorial 3.pdf", sentList[1]) { byteArrayOf(1) }
        val askBody =
            """{"v":1,"document":"Tutorial 3.pdf","questionId":1,"questionNumber":1,"kind":"ask",""" +
                """"heightPt":842.0,"timestamp":950,"circled":true,"boxPt":[10.0,20.0,110.0,80.0],""" +
                """"pageSizePt":[${Paper.WIDTH_PT}.0,842.0],"png":"AQ=="}"""
        assertEquals(askBody, bodies[0])
        assertFalse("circled" in bodies[1])
        assertFalse("boxPt" in bodies[1])
        assertFalse("pageSizePt" in bodies[1])
    }

    @Test
    fun `writing after pen lift stays saved on disk and never enters the frozen Ask`() {
        val pad = written()
        val frozen = pad.question(1)
        val box = PageRect(10f, 20f, 110f, 80f)
        // Student keeps writing during the 3 s undo window, and even grows the page.
        pad.add(
            1,
            Stroke(
                StrokeId("newer"),
                PageId.ofPdfPage(0),
                Tool.PEN,
                -1,
                2f,
                2L,
                listOf(StrokePoint(10f, 800f, 0.5f, 0)),
            ),
        )
        var result: SentQuestion? = null
        pad.askQuestion(frozen, box, liftedMs = 1000L) { result = it.getOrThrow() }
        // Even another stroke queued before the save thread runs must survive.
        pad.add(
            1,
            Stroke(
                StrokeId("newest"),
                PageId.ofPdfPage(0),
                Tool.PEN,
                -1,
                2f,
                3L,
                listOf(StrokePoint(20f, 810f, 0.5f, 0)),
            ),
        )
        clock.advance(0)
        assertTrue("newer ink stays saved", "newer" in File(padPath(), "1.json").readText())
        clock.advance(ScratchPad.SAVE_DELAY_MS)

        val saved = File(padPath(), "1.json").readText()
        assertTrue("newer ink stays saved", "newer" in saved)
        assertTrue("newest ink stays saved", "newest" in saved)
        val sentAsk = checkNotNull(result)
        assertEquals(
            "frozen Question has only the stroke from lift time",
            listOf("working"),
            sentAsk.question.strokes.map { it.id.value },
        )
        assertEquals(842f, sentAsk.question.heightPt)
        val marker = File(sent, "1-1000.json").readText()
        assertTrue("marker uses frozen height", """"heightPt":842.0""" in marker)
        assertTrue("marker uses frozen pageSizePt", """"pageSizePt":[${Paper.WIDTH_PT}.0,842.0]""" in marker)
        assertTrue("the Question is still unsent", pad.hasUnsentWriting(1))
    }

    @Test
    fun `two circled Asks within a second on one Question are both sent with unique timestamps`() {
        val pad = written()
        val frozen = pad.question(1)
        val box = PageRect(10f, 20f, 110f, 80f)
        pad.askQuestion(frozen, box, liftedMs = 1000L) {}
        pad.askQuestion(frozen, box, liftedMs = 1200L) {}
        pad.askQuestion(frozen, box, liftedMs = 1200L) {}
        clock.advance(0)
        assertEquals(listOf("1-1000.json", "1-1200.json", "1-1201.json"), names())
    }

    @Test
    fun `an older Question Ask marker without circled is still read`() {
        sent.mkdirs()
        File(sent, "1-1000.json").writeText("""{"questionId":1,"heightPt":842.0,"timestamp":1000,"kind":"ask"}""")
        assertEquals(ScratchSend.ASK, ScratchStore(pdf).sentChoice(1, 1000))
        val doneFile =
            File(sent, "1-1001.json").apply {
                writeText("""{"questionId":1,"heightPt":842.0,"timestamp":1001}""")
            }
        assertEquals(ScratchSend.SKIP, ScratchStore(pdf).sentChoice(1, 1001))
        assertTrue(doneFile.exists())
    }

    @Test
    fun `a batch save never overwrites a newer Question already saved by an Ask`() {
        val openPad = open()
        openPad.newQuestion()
        openPad.write("s1")
        openPad.write("s2")
        val frozen = openPad.question(1)
        val pageAsk = PageAsk(PageId.ofPdfPage(0), 1, PageRect(0f, 0f, 10f, 10f), 595f, 842f, circled = true)
        // Runs inside saveNow()'s outgoing list right before askQuestion saves the newest Question.
        openPad.askPage(
            pageAsk,
            saveInk = {
                openPad.write("s3")
                true
            },
            complete = {},
        )
        openPad.askQuestion(frozen, PageRect(10f, 20f, 110f, 80f), liftedMs = 1_000L) {}

        openPad.saveNow()
        clock.advance(ScratchPad.SAVE_DELAY_MS)

        val onDisk = File(padPath(), "1.json").readText()
        assertEquals(listOf("s1", "s2", "s3"), openPad.question(1).strokes.map { it.id.value })
        assertEquals(SaveStatus.SAVED, openPad.status)
        assertTrue("disk keeps s1", "s1" in onDisk)
        assertTrue("disk keeps s2", "s2" in onDisk)
        assertTrue("disk keeps s3 written during saveNow", "s3" in onDisk)
    }

    private fun padPath() = pad
}
