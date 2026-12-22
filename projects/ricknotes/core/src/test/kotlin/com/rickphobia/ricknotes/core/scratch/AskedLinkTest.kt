package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.FileTime

/** What ties a Question to the asked question it answers. */
class AskedLinkTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Week 1.pdf").toPath() }
    private val store by lazy { ScratchStore(pdf) }
    private val pad get() = File(temp.root, "Week 1.pdf.scratch")
    private val link = AskedLink(1_766_400_000_000, 198.5f)
    private val answer = Question(4, 1040f, listOf(stroke("one")), link)

    private fun stroke(id: String) =
        Stroke(StrokeId(id), PageId.ofPdfPage(0), Tool.PEN, -1, 2f, 1L, listOf(StrokePoint(10f, 300f, 0.5f, 0)))

    @Test
    fun `the link survives a restart and stays out of the Question's own file`() {
        store.save(answer, 1)
        assertEquals(answer, ScratchStore(pdf).questions().single())
        val file = File(pad, "4.json").readText()
        assertEquals("what an older app reads", answer.copy(asked = null), decodeQuestion(4, file, "4.json"))
    }

    @Test
    fun `the link is there before the Question, so a kill in between loses no question`() {
        File(pad, "4.json").mkdirs() // The Question's own write fails.
        assertTrue(runCatching { store.save(answer, 1) }.isFailure)
        assertTrue(File(pad, "links/4.json").exists())
    }

    @Test
    fun `a new Question doesn't take over the link of one that is gone`() {
        store.save(answer, 1)
        File(pad, "4.json").delete()
        store.save(answer.copy(asked = null), 2)
        assertNull(store.questions().single().asked)
    }

    @Test
    fun `a broken link leaves the ink readable and savable`() {
        store.save(answer, 1)
        val file = File(pad, "links/4.json")
        for (text in listOf("", "{", """{"askedId":0,"headPt":5}""")) {
            file.writeText(text)
            assertEquals(answer.copy(asked = null), store.questions().single())
        }
        store.save(answer.copy(heightPt = 2000f, asked = null), 2)
        assertEquals(2000f, store.questions().single().heightPt)
    }

    @Test
    fun `askedId goes in the marker and the instant Send, and only for an asked question`() {
        store.send(answer, 50, ScratchSend.SURE)
        store.send(answer.copy(id = 5, asked = null), 60, ScratchSend.STUCK)
        val marked = Json.parseToJsonElement(File(pad, "sent/4-50.json").readText()).jsonObject
        assertEquals("1766400000000", marked["askedId"].toString())
        assertFalse("askedId" in File(pad, "sent/5-60.json").readText())
        assertEquals(ScratchSend.SURE, store.sentChoice(4, 50))

        val bodies = mutableListOf<String>()
        val sends = InstantSend({ _, body -> 200.also { bodies.add(body.decodeToString()) } }, {})
        val address = checkNotNull(ReceiverAddress.parse("https://example.test"))
        for (question in listOf(answer, answer.copy(asked = null))) {
            sends.deliver(address, "a.pdf", SentQuestion(question, ScratchSend.SKIP, 50)) { byteArrayOf(1) }
        }
        assertTrue(""""askedId":1766400000000""" in bodies[0])
        assertFalse("askedId" in bodies[1])
    }

    @Test
    fun `a Question counts as sent until ink is saved after its last marker`() {
        assertEquals(emptySet<Int>(), store.sentAsSaved())
        store.send(answer, 50, ScratchSend.SURE)
        store.save(answer.copy(id = 5), 50)
        assertEquals(setOf(4), store.sentAsSaved())
        val marker = File(pad, "sent/4-50.json").toPath()
        val later = FileTime.fromMillis(Files.getLastModifiedTime(marker).toMillis() + 5)
        Files.setLastModifiedTime(File(pad, "4.json").toPath(), later)
        assertEquals(emptySet<Int>(), store.sentAsSaved())
    }

    @Test
    fun `saving and sending leave the asked files as they were`() {
        val file = File(pad, "asked/1766400000000.md").apply { parentFile.mkdirs() }.apply { writeText("Find V.") }
        val before = file.lastModified()
        store.send(answer, 50, ScratchSend.SURE)
        assertEquals("Find V." to before, file.readText() to file.lastModified())
        assertEquals(
            listOf(file.name),
            file.parentFile
                .list()
                .orEmpty()
                .toList(),
        )
    }
}
