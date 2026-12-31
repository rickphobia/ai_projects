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

class LessonTopicTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Week 3.pdf").toPath() }
    private val privateRoot by lazy { temp.newFolder("private").toPath() }
    private val received by lazy { ReceivedItems(privateRoot, pdf) }
    private val synced by lazy { temp.newFolder("Week 3.pdf.scratch", "lessons") }
    private val validJson = """{"number":"7.1","at":1,"of":6}"""
    private val validFile = """{"topic":$validJson}"""
    private val expected = LessonTopic("7.1", 1, 6)
    private val log = mutableListOf<String>()

    private fun lesson() = Lessons(pdf, received.lessons).look().single()

    private fun receive(
        topic: String,
        kind: String = "lesson",
    ): Boolean {
        val item = """{"kind":"$kind","id":"1000","text":"Pull it.","topic":$topic}"""
        val get = NewItemsGet { _, _, _ -> ReceiverAnswer(200, """{"v":1,"next":7,"items":[$item]}""".toByteArray()) }
        return NewItemsPoll("a.pdf", received, get, log::add).ask(checkNotNull(ReceiverAddress.parse("https://a.test")))
    }

    @Test
    fun `receiver keeps chapter and subchapter progress separately`() {
        val topic = """{"number":"8.2","at":1,"of":5,"chapterAt":7,"chapterOf":11}"""
        assertTrue(receive(topic))
        assertEquals("""{"topic":$topic}""", lesson().topic?.encode())
    }

    @Test
    fun `incomplete or invalid chapter counts leave the topic intact`() {
        File(synced, "1000.md").writeText("Pull it.")
        val file = File(synced, "1000.json")
        val invalid =
            listOf(
                """"chapterAt":1""",
                """"chapterOf":11""",
                """"chapterAt":"2","chapterOf":11""",
                """"chapterAt":0,"chapterOf":11""",
                """"chapterAt":12,"chapterOf":11""",
            )
        for (fields in invalid) {
            file.writeText("""{"topic":{"number":"7.1","at":1,"of":6,$fields}}""")
            assertEquals(fields, expected, Lessons(pdf).look().single().topic)
        }
    }

    @Test
    fun `a topic from the receiver is kept and survives a restart`() {
        assertTrue(receive(validJson))
        assertEquals("Pull it.", lesson().words)
        assertEquals(expected, lesson().topic)
        val restarted = ReceivedItems(privateRoot, pdf)
        assertEquals(
            expected,
            Lessons(pdf, restarted.lessons)
                .look()
                .single()
                .topic,
        )
    }

    @Test
    fun `a topic by the sync accepts spacing, unknown keys and valid edge values`() {
        File(synced, "1000.md").writeText("Pull it.")
        val file = File(synced, "1000.json")
        file.writeText(
            """
            {
              "extra": true,
              "topic": {
                "of": 999,
                "at": 999,
                "number": "A.2b.10.x",
                "note": "ignored"
              }
            }
            """.trimIndent(),
        )
        assertEquals(LessonTopic("A.2b.10.x", 999, 999), Lessons(pdf).look().single().topic)

        val padded = validFile + " ".repeat(MAX_TOPIC_BYTES.toInt() - validFile.toByteArray().size)
        assertEquals(MAX_TOPIC_BYTES.toInt(), padded.toByteArray().size)
        file.writeText(padded)
        assertTrue(file.setLastModified(file.lastModified() + 5_000))
        assertEquals(expected, Lessons(pdf).look().single().topic)

        file.writeText("""{"topic":{"number":"123456789012","at":1,"of":1}}""")
        assertTrue(file.setLastModified(file.lastModified() + 10_000))
        assertEquals(LessonTopic("123456789012", 1, 1), Lessons(pdf).look().single().topic)
    }

    private val brokenValues =
        listOf(
            "null",
            "[]",
            """"7.1"""",
            "42",
            "true",
            "{}",
            """{"at":1,"of":6}""",
            """{"number":"7.1","of":6}""",
            """{"number":"7.1","at":1}""",
            """{"number":"","at":1,"of":6}""",
            """{"number":".","at":1,"of":6}""",
            """{"number":".7","at":1,"of":6}""",
            """{"number":"7.","at":1,"of":6}""",
            """{"number":"7..1","at":1,"of":6}""",
            """{"number":"7 1","at":1,"of":6}""",
            """{"number":"7-1","at":1,"of":6}""",
            """{"number":"7_1","at":1,"of":6}""",
            """{"number":"1234567890123","at":1,"of":6}""",
            """{"number":7.1,"at":1,"of":6}""",
            """{"number":true,"at":1,"of":6}""",
            """{"number":null,"at":1,"of":6}""",
            """{"number":"7.1","at":0,"of":6}""",
            """{"number":"7.1","at":-1,"of":6}""",
            """{"number":"7.1","at":3,"of":2}""",
            """{"number":"7.1","at":1,"of":1000}""",
            """{"number":"7.1","at":1000,"of":1000}""",
            """{"number":"7.1","at":"1","of":6}""",
            """{"number":"7.1","at":1,"of":"6"}""",
            """{"number":"7.1","at":1.0,"of":6}""",
            """{"number":"7.1","at":1,"of":6.5}""",
            """{"number":"7.1","at":true,"of":6}""",
            """{"number":"7.1","at":1,"of":null}""",
        )

    @Test
    fun `broken topics by the receiver give no topic, keep the Lesson and log nothing passed over`() {
        for (bad in brokenValues) {
            assertTrue(bad, receive(bad))
            assertEquals(bad, "Pull it.", lesson().words)
            assertNull(bad, lesson().topic)
        }
        assertEquals(emptyList<String>(), log.filter { "passed over" in it })
    }

    @Test
    fun `broken, half-written, non-UTF-8 or too-big topics by the sync give no topic and keep the Lesson`() {
        File(synced, "1000.md").writeText("Pull it.")
        val file = File(synced, "1000.json")
        val lessons = Lessons(pdf)
        for ((index, bad) in brokenValues.withIndex()) {
            file.writeText("""{"topic":$bad}""")
            assertTrue(file.setLastModified(1_000_000L + index * 2_000L))
            val seen = lessons.look().single()
            assertEquals(bad, "Pull it.", seen.words)
            assertNull(bad, seen.topic)
        }
        val extraSyncBad =
            listOf(
                ByteArray(0),
                """{"topic":{"number":"7.1"""".toByteArray(),
                "not json".toByteArray(),
                """[1,2,3]""".toByteArray(),
                "null".toByteArray(),
                """{"topic":{"number":"7.1","at":1,"of":6}}""".toByteArray() + byteArrayOf(0xFF.toByte()),
                byteArrayOf('{'.code.toByte(), 0xFF.toByte(), '}'.code.toByte()),
                (validFile + " ".repeat(MAX_TOPIC_BYTES.toInt() + 1 - validFile.toByteArray().size)).toByteArray(),
            )
        for ((index, raw) in extraSyncBad.withIndex()) {
            file.writeBytes(raw)
            assertTrue(file.setLastModified(2_000_000L + index * 2_000L))
            val seen = lessons.look().single()
            assertEquals("index $index", "Pull it.", seen.words)
            assertNull("index $index", seen.topic)
        }
    }

    @Test
    fun `only a Lesson has a topic`() {
        assertTrue(receive(validJson, kind = "asked"))
        assertEquals(
            listOf("1000.md"),
            received.asked
                .toFile()
                .list()
                .orEmpty()
                .toList(),
        )
        assertNull(askedKey("1000.json"))
        val questions = temp.newFolder("Week 3.pdf.scratch", "asked")
        File(questions, "2000.json").writeText(validFile)
        assertEquals(listOf(1000L), AskedQuestions(pdf, received.asked).look().map { it.id })
    }

    @Test
    fun `a topic arriving before words or picture waits for them`() {
        File(synced, "1000.json").writeText(validFile)
        val lessons = Lessons(pdf)
        assertEquals(emptyList<Lesson>(), lessons.look())
        File(synced, "1000.html").writeText("<!doctype html><p>hi</p></html>\n")
        assertEquals(emptyList<Lesson>(), lessons.look())
        File(synced, "1000.md").writeText("Pull it.")
        assertEquals(expected, lessons.look().single().topic)
    }

    @Test
    fun `a topic that arrives late or changes is picked up by the same Lessons object`() {
        File(synced, "1000.md").writeText("Pull it.")
        val lessons = Lessons(pdf)
        assertNull(lessons.look().single().topic)
        val file = File(synced, "1000.json").apply { writeText(validFile) }
        assertEquals(expected, lessons.look().single().topic)
        val updated = """{"topic":{"number":"7.2","at":2,"of":6}}"""
        file.writeText(updated)
        assertTrue(file.setLastModified(file.lastModified() + 5_000))
        assertEquals(LessonTopic("7.2", 2, 6), lessons.look().single().topic)
    }

    @Test
    fun `by both ways the app copy serves while synced is half written, then goes once synced is whole`() {
        assertTrue(receive(validJson))
        val own = received.lessons.resolve("1000.json").toFile()
        assertTrue(own.exists())
        val syncedFile = File(synced, "1000.json").apply { writeText("""{"topic":{"number":"7.1",""") }
        val lessons = Lessons(pdf, received.lessons)
        assertEquals(expected, lessons.look().single().topic)
        assertTrue(own.exists())

        // Differently spaced, so a different length from the app's copy, still counts as whole.
        syncedFile.writeText("{\n  \"topic\": { \"number\": \"7.1\", \"at\": 1, \"of\": 6 }\n}\n")
        assertTrue(syncedFile.setLastModified(syncedFile.lastModified() + 5_000))
        assertEquals(expected, lessons.look().single().topic)
        assertFalse(own.exists())
    }
}
