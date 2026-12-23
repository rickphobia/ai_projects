package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.scratch.Question
import com.rickphobia.ricknotes.core.scratch.ScratchStore
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

class InkFileNotReadTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `an Ink file that is there but gives an I-O error opens read-only and is left alone`() {
        val pdf = folder.newFile("Week 1.pdf").toPath()
        // Reading a folder fails as a bad disk does.
        val inkFile = Files.createDirectory(pdf.resolveSibling("Week 1.pdf.ink.json"))

        val session = DocumentSession.open(pdf, 3, FakeClock())

        assertTrue(session.readOnly)
        assertTrue(session.warnings.single() is SessionWarning.InkFileUnreadable)
        assertThrows(IllegalStateException::class.java) { session.hideNotMistakes(emptySet()) }
        session.saveNow()
        assertTrue(Files.isDirectory(inkFile))
    }

    private val pdf: Path by lazy { folder.newFile("Week 2.pdf").toPath() }
    private val inkFile get() = pdf.resolveSibling("Week 2.pdf.ink.json")
    private val stroke =
        Stroke(StrokeId("a"), PageId.ofPdfPage(0), Tool.PEN, -1, 2f, 1L, listOf(StrokePoint(1f, 2f, 0.5f, 0)))
    private val attempts = mutableListOf<Path>()
    private val readAgain = mutableListOf<String>()
    private val listener =
        object : SaveListener {
            override fun readAgain(
                fileName: String,
                error: IOException,
            ) {
                readAgain += "$fileName: ${error.message}"
            }
        }

    /** The disk, with its first [times] reads failing as Android's do. */
    private fun failing(times: Int) =
        FileReading(listOf(0, 0, 0)) { file ->
            attempts.add(file)
            if (attempts.size <= times) throw IOException("I/O error ${attempts.size}")
            Files.readAllBytes(file)
        }

    private fun open(reading: FileReading) =
        DocumentSession.open(InkFileStore(pdf, reading = reading), 3, FakeClock(), listener)

    private fun saveInk() =
        DocumentSession.open(pdf, 3, FakeClock()).run {
            addStroke(stroke)
            saveNow()
        }

    @Test
    fun `an Ink file that can't be read twice and then can opens with its ink and no warning`() {
        saveInk()

        val session = open(failing(times = 2))

        assertEquals(listOf(stroke), session.strokes)
        assertEquals(emptyList<SessionWarning>(), session.warnings)
        assertFalse(session.readOnly)
        assertEquals(listOf("Week 2.pdf.ink.json: I/O error 1"), readAgain)
    }

    @Test
    fun `an Ink file that never can be read opens read-only with the cause and is left alone`() {
        saveInk()
        val before = Files.readAllBytes(inkFile)

        val session = open(failing(times = Int.MAX_VALUE))
        session.saveNow()

        assertTrue(session.readOnly)
        val warning = session.warnings.single() as SessionWarning.InkFileUnreadable
        assertEquals("I/O error 4", warning.error.cause?.message)
        assertEquals("read 4 times, then given up", 4, attempts.size)
        assertEquals(emptyList<String>(), readAgain)
        assertArrayEquals(before, Files.readAllBytes(inkFile))
    }

    @Test
    fun `a file that reads at once, a damaged one and a missing one are each read once at most`() {
        open(failing(times = 0))
        assertEquals("a missing file", 0, attempts.size)

        Files.write(inkFile, "{".toByteArray())
        assertTrue(open(failing(times = 0)).readOnly)
        assertEquals("a damaged file", 1, attempts.size)

        Files.delete(inkFile)
        saveInk()
        attempts.clear()
        assertEquals(listOf(stroke), open(failing(times = 0)).strokes)
        assertEquals("a good file", 1, attempts.size)
        assertEquals(emptyList<String>(), readAgain)
    }

    @Test
    fun `a file that goes missing between two reads counts as missing`() {
        saveInk()
        val vanishing =
            FileReading(listOf(0, 0, 0)) { file ->
                attempts.add(file)
                Files.deleteIfExists(inkFile)
                if (attempts.size == 1) throw IOException("I/O error")
                Files.readAllBytes(file)
            }

        assertEquals(emptyList<Stroke>(), open(vanishing).strokes)
        assertEquals(2, attempts.size)
    }

    @Test
    fun `a Question that can't be read twice and then can is read, and one that never can stays as it is`() {
        val question = Question(1, 800f, listOf(stroke))
        ScratchStore(pdf).save(question, 1)
        val file = pdf.resolveSibling("Week 2.pdf.scratch/1.json")
        val before = Files.readAllBytes(file)

        assertEquals(listOf(question), ScratchStore(pdf, failing(times = 2), listener::readAgain).questions())
        assertEquals(listOf("Week 2.pdf.scratch/1.json: I/O error 1"), readAgain)

        attempts.clear()
        val never = ScratchStore(pdf, failing(times = Int.MAX_VALUE), listener::readAgain)
        assertThrows(IOException::class.java) { never.questions() }
        assertThrows(IOException::class.java) { never.save(question.copy(strokes = emptyList()), 2) }
        assertArrayEquals(before, Files.readAllBytes(file))
    }
}
