package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TopicNumbersTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Week 4.pdf").toPath() }
    private val privateRoot by lazy { temp.newFolder("private").toPath() }
    private val received by lazy { ReceivedItems(privateRoot, pdf) }
    private val syncedAsked by lazy { temp.newFolder("Week 4.pdf.scratch", "asked") }
    private val syncedLessons by lazy { temp.newFolder("Week 4.pdf.scratch", "lessons") }
    private val log = mutableListOf<String>()

    private fun receive(
        kind: String,
        id: String,
        extra: String,
    ): Boolean {
        val item = """{"kind":"$kind","id":"$id","text":"Body",$extra}"""
        val get = NewItemsGet { _, _, _ -> ReceiverAnswer(200, """{"v":1,"next":7,"items":[$item]}""".toByteArray()) }
        return NewItemsPoll("a.pdf", received, get, log::add).ask(checkNotNull(ReceiverAddress.parse("https://a.test")))
    }

    @Test
    fun `receiver keeps topicNumbers for asked and lesson, and drops them for reply`() {
        assertTrue(receive("asked", "1000", """"topicNumbers":["8.1.9","8.1.14","8.1.15"]"""))
        assertTrue(
            receive(
                "lesson",
                "2000",
                """"topic":{"number":"8.1.9","at":1,"of":1},"topicNumbers":["8.1.9","8.1.14"]""",
            ),
        )
        assertTrue(receive("reply", "1-1", """"topicNumbers":["8.1.9"]"""))

        val asked = AskedQuestions(pdf, received.asked).look().single()
        assertEquals(listOf("8.1.9", "8.1.14", "8.1.15"), asked.topicNumbers)
        val lesson = Lessons(pdf, received.lessons).look().single()
        assertEquals(LessonTopic("8.1.9", 1, 1), lesson.topic)
        assertEquals(listOf("8.1.9", "8.1.14"), lesson.topicNumbers)
        assertEquals(
            listOf("1-1.md"),
            received.replies
                .toFile()
                .list()
                .orEmpty()
                .toList(),
        )
    }

    @Test
    fun `bad entries are dropped, duplicates removed, and valid numbers capped at 50`() {
        val many = (1..55).map { """"1.$it"""" }
        val raw = (listOf(""""bad-1"""", "42", "null", """""""", """"1.1"""") + many).joinToString(",")
        File(syncedAsked, "1000.md").writeText("Question")
        File(syncedAsked, "1000.json").writeText("""{"topicNumbers":[$raw]}""")
        val numbers = AskedQuestions(pdf).look().single().topicNumbers
        assertEquals(MAX_TOPIC_NUMBERS, numbers.size)
        assertEquals("1.1", numbers.first())
        assertEquals("1.50", numbers.last())
    }

    @Test
    fun `broken, non-array, empty, non-UTF-8 and too-big JSON give empty topicNumbers`() {
        File(syncedAsked, "1000.md").writeText("Question")
        val file = File(syncedAsked, "1000.json")
        val reader = AskedQuestions(pdf)
        val valid = """{"topicNumbers":["8.1.9"]}"""
        val cases =
            listOf(
                ByteArray(0),
                """{"topicNumbers":"8.1.9"}""".toByteArray(),
                """{"topicNumbers":["bad-1","1..2"]}""".toByteArray(),
                """{"topicNumbers":["8.1.9"""".toByteArray(),
                valid.toByteArray() + byteArrayOf(0xFF.toByte()),
                (valid + " ".repeat(MAX_TOPIC_BYTES.toInt() + 1 - valid.toByteArray().size)).toByteArray(),
            )
        for ((index, raw) in cases.withIndex()) {
            file.writeBytes(raw)
            assertTrue(file.setLastModified(1_000_000L + index * 2_000L))
            val item = reader.look().single()
            assertEquals("index $index", "Question", item.words)
            assertEquals("index $index", emptyList<String>(), item.topicNumbers)
        }
    }

    @Test
    fun `late JSON is picked up by the same AskedQuestions object and JSON alone makes no item`() {
        File(syncedAsked, "2000.json").writeText("""{"topicNumbers":["8.1.9"]}""")
        val reader = AskedQuestions(pdf)
        assertNull(askedKey("2000.json"))
        assertEquals(emptyList<Asked>(), reader.look())

        File(syncedAsked, "1000.md").writeText("Question")
        assertEquals(emptyList<String>(), reader.look().single().topicNumbers)

        val json = File(syncedAsked, "1000.json").apply { writeText("""{"topicNumbers":["8.1.9"]}""") }
        assertEquals(listOf("8.1.9"), reader.look().single().topicNumbers)
        json.writeText("""{"topicNumbers":["8.1.14","8.1.15"]}""")
        assertTrue(json.setLastModified(json.lastModified() + 5_000))
        assertEquals(listOf("8.1.14", "8.1.15"), reader.look().single().topicNumbers)
    }

    @Test
    fun `app copy serves while synced topicNumbers JSON is half written, then goes once whole`() {
        assertTrue(receive("asked", "1000", """"topicNumbers":["8.1.9"]"""))
        val own = received.asked.resolve("1000.json").toFile()
        assertTrue(own.exists())

        val synced = File(syncedAsked, "1000.json").apply { writeText("""{"topicNumbers":["8.1.""") }
        val reader = AskedQuestions(pdf, received.asked)
        assertEquals(listOf("8.1.9"), reader.look().single().topicNumbers)
        assertTrue(own.exists())

        synced.writeText("{\n  \"topicNumbers\": [ \"8.1.9\", \"8.1.14\" ]\n}\n")
        assertTrue(synced.setLastModified(synced.lastModified() + 5_000))
        assertEquals(listOf("8.1.9", "8.1.14"), reader.look().single().topicNumbers)
        assertFalse(own.exists())
    }

    @Test
    fun `synced lesson JSON with only topic counts as whole`() {
        assertTrue(receive("lesson", "1000", """"topic":{"number":"7.1","at":1,"of":6}"""))
        val own = received.lessons.resolve("1000.json").toFile()
        assertTrue(own.exists())
        File(syncedLessons, "1000.json").writeText("""{ "topic": { "number": "7.1", "at": 1, "of": 6 } }""")
        assertEquals(LessonTopic("7.1", 1, 6), Lessons(pdf, received.lessons).look().single().topic)
        assertFalse(own.exists())
    }
}
