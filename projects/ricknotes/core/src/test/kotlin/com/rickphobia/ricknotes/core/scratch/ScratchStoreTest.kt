package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.export.ExportPlan
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.inkfile.InkFileCodec
import com.rickphobia.ricknotes.core.inkfile.InkFileDamaged
import com.rickphobia.ricknotes.core.session.DocumentSession
import com.rickphobia.ricknotes.core.session.FakeClock
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.nio.file.Files

class ScratchStoreTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("My notes.pdf").toPath() }
    private val pad by lazy { ScratchStore(pdf) }
    private val folder get() = temp.root.resolve("My notes.pdf.scratch")
    private val sent get() = folder.resolve("sent")
    private val first = Question(1, 800f, listOf(stroke("one", 20f)))
    private val second = Question(2, 3 * 800f, listOf(stroke("two", 2390f)))

    private fun stroke(
        id: String,
        y: Float,
    ) = Stroke(StrokeId(id), PageId.ofPdfPage(0), Tool.PEN, -1, 2f, 1L, listOf(StrokePoint(10f, y, 0.5f, 0)))

    @Test
    fun `a damaged Send marker identifies its file`() {
        assertTrue(sent.mkdirs())
        val marker = sent.resolve("1-5.json")
        val fields = """"questionId":1,"heightPt":800.0,"timestamp":5"""
        for (text in listOf("{", """{$fields,"kind":"other"}""", """{$fields,"kind":"stuck","confidence":75}""")) {
            marker.writeText(text)
            val failure = assertThrows(InkFileDamaged::class.java) { pad.sentChoice(1, 5) }
            assertEquals(marker.name, failure.fileName)
        }
        marker.writeBytes(byteArrayOf(-1))
        val invalidUtf8 = assertThrows(InkFileDamaged::class.java) { pad.sentChoice(1, 5) }
        assertEquals(marker.name, invalidUtf8.fileName)
    }

    @Test
    fun `Part 1 marker reads as Done without Confidence`() {
        assertTrue(sent.mkdirs())
        sent.resolve("2-123.json").writeText("""{"questionId":2,"heightPt":2400.0,"timestamp":123}""")
        assertEquals(ScratchSend.SKIP, pad.sentChoice(2, 123))
    }

    @Test
    fun `Done records the chosen Confidence and Stuck omits it`() {
        val choices = listOf(ScratchSend.GUESS, ScratchSend.UNSURE, ScratchSend.FAIRLY_SURE, ScratchSend.SURE)
        for ((choice, percent) in choices.zip(listOf(25, 50, 75, 100))) {
            val timestamp = 1000L + percent
            pad.send(first, timestamp, choice)
            val expected =
                """{"questionId":1,"heightPt":800.0,"timestamp":$timestamp,"kind":"done","confidence":$percent}"""
            val actual = sent.resolve("1-$timestamp.json").readText()
            assertEquals(choice, pad.sentChoice(1, timestamp))
            assertEquals(Json.parseToJsonElement(expected), Json.parseToJsonElement(actual))
        }
        pad.send(first, 101, ScratchSend.STUCK)
        assertEquals(ScratchSend.STUCK, pad.sentChoice(1, 101))
        assertEquals(
            Json.parseToJsonElement("""{"questionId":1,"heightPt":800.0,"timestamp":101,"kind":"stuck"}"""),
            Json.parseToJsonElement(sent.resolve("1-101.json").readText()),
        )
    }

    @Test
    fun `two Questions reopen in order with the last stroke three screens down`() {
        assertTrue(pad.questions().isEmpty())
        assertFalse(folder.exists())
        pad.save(second, 10)
        pad.save(first, 11)
        val names =
            listOf(".1.json.tmp", "01.json", "+1.json", "3.json\n", "0.json", "1 copy.json", "999999999999.json")
        for (name in names) {
            folder.resolve(name).writeText("not a Question")
        }
        assertEquals(listOf(first, second), ScratchStore(pdf).questions())
        val file = folder.resolve("2.json")
        assertEquals(second.strokes, InkFileCodec.decode(file.readText(), file.name).strokes)
    }

    @Test
    fun `send saves changes and writes exactly one marker with id height and time`() {
        pad.save(second.copy(heightPt = 800f, strokes = emptyList()), 5)
        pad.send(second, 123, ScratchSend.SKIP)
        assertEquals(listOf(second), ScratchStore(pdf).questions())
        val marker = sent.listFiles()!!.single()
        assertEquals("2-123.json", marker.name)
        assertEquals(
            Json.parseToJsonElement("""{"questionId":2,"heightPt":2400.0,"timestamp":123,"kind":"done"}"""),
            Json.parseToJsonElement(marker.readText()),
        )
        assertThrows(IOException::class.java) { pad.send(second, 123, ScratchSend.SKIP) }
        assertEquals(listOf(marker), sent.listFiles()!!.toList())
    }

    @Test
    fun `failed stroke write leaves no sent file and preserves previous Question`() {
        pad.save(first, 1)
        assertTrue(folder.resolve(".1.json.tmp").mkdir())
        val failure =
            assertThrows(IOException::class.java) {
                pad.send(first.copy(strokes = emptyList()), 2, ScratchSend.SKIP)
            }
        assertFalse("a failed save isn't a failed marker", failure is SendMarkerFailed)
        assertFalse(sent.exists())
        assertEquals(listOf(first), pad.questions())
    }

    @Test
    fun `failed marker write leaves saved strokes and the previous Version`() {
        pad.save(first, 1)
        pad.save(first, 2)
        assertFalse(folder.resolve(".versions").exists())
        val before = folder.resolve("1.json").readText()
        sent.createNewFile()
        val changed = first.copy(heightPt = 1500f)
        assertThrows(SendMarkerFailed::class.java) { pad.send(changed, 3, ScratchSend.SKIP) }
        assertEquals(listOf(changed), pad.questions())
        assertEquals(before, folder.resolve(".versions/1.json.3.version").readText())
    }

    @Test
    fun `damaged or mismatched Question never gets overwritten or sent`() {
        pad.save(first, 1)
        val file = folder.resolve("1.json")
        val good = file.readText()
        for (bad in listOf("", "   ", "{", "{}", good.replace("800.0", "-1"), second.record().toString())) {
            file.writeText(bad)
            assertThrows(InkFileDamaged::class.java) { pad.questions() }
            assertThrows(InkFileDamaged::class.java) { pad.send(first, 2, ScratchSend.SKIP) }
            assertEquals(bad, file.readText())
            assertFalse(sent.exists())
        }
    }

    @Test
    fun `invalid pages and numbers are refused`() {
        assertThrows(IllegalArgumentException::class.java) { first.copy(id = 0) }
        for (height in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertThrows(IllegalArgumentException::class.java) { first.copy(heightPt = height) }
        }
        val wrong = first.strokes.single().copy(pageId = PageId.ofPdfPage(1))
        assertThrows(IllegalArgumentException::class.java) { first.copy(strokes = listOf(wrong)) }
        assertThrows(IllegalArgumentException::class.java) { pad.send(first, -1, ScratchSend.SKIP) }
        assertFalse(folder.exists())
    }

    @Test
    fun `missing Document and linked scratch folder refuse writes`() {
        val missing = ScratchStore(pdf.resolveSibling("missing.pdf"))
        assertThrows(IOException::class.java) { missing.save(first, 1) }
        val other = temp.newFolder("other")
        Files.createSymbolicLink(folder.toPath(), other.toPath())
        assertThrows(IOException::class.java) { pad.send(first, 1, ScratchSend.SKIP) }
        assertTrue(other.listFiles()!!.isEmpty())
    }

    @Test
    fun `links inside the pad cannot redirect stroke or signal writes`() {
        val other = temp.newFile("other").toPath()
        pad.save(first, 1)
        Files.createSymbolicLink(folder.resolve(".1.json.tmp").toPath(), other)
        assertThrows(IOException::class.java) { pad.send(first.copy(heightPt = 900f), 2, ScratchSend.SKIP) }
        Files.createSymbolicLink(folder.resolve("2.json").toPath(), other)
        assertThrows(IOException::class.java) { pad.send(second, 3, ScratchSend.SKIP) }
        Files.createSymbolicLink(sent.toPath(), temp.newFolder("outside").toPath())
        assertThrows(IOException::class.java) { pad.send(first, 4, ScratchSend.SKIP) }
        assertEquals(0L, Files.size(other))
        assertTrue(sent.listFiles()!!.isEmpty())
    }

    @Test
    fun `scratch ink leaves every exported page unchanged`() {
        fun open() = DocumentSession.open(pdf, 3, FakeClock())
        open().apply {
            addStroke(stroke("document", 50f))
            saveNow()
        }
        val before = ExportPlan.of(open().snapshot(), true) as ExportPlan.WithInk
        assertEquals(3, before.pages.size)
        pad.send(second, 10, ScratchSend.SKIP)
        assertEquals(before, ExportPlan.of(open().snapshot(), true))
    }
}
