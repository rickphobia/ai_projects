package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DrawingTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Week 3.pdf").toPath() }
    private val received by lazy { ReceivedItems(temp.newFolder("private").toPath(), pdf) }
    private val synced by lazy { temp.newFolder("Week 3.pdf.scratch", "lessons") }
    private val page = "<!doctype html><title>A machine</title><p>σ = F ÷ A</p></html>\n"
    private val log = mutableListOf<String>()

    private fun lesson() = Lessons(pdf, received.lessons).look().single()

    private fun receive(
        html: String,
        kind: String = "lesson",
    ): Boolean {
        val item = """{"kind":"$kind","id":"1000","text":"Pull it.","html":$html}"""
        val get = NewItemsGet { _, _, _ -> ReceiverAnswer(200, """{"v":1,"next":7,"items":[$item]}""".toByteArray()) }
        return NewItemsPoll("a.pdf", received, get, log::add).ask(checkNotNull(ReceiverAddress.parse("https://a.test")))
    }

    private fun quoted(text: String) = JsonPrimitive(text).toString()

    @Test
    fun `a drawing from the receiver is kept as it came, also after a restart`() {
        assertTrue(receive(quoted(page)))
        assertEquals("Pull it.", lesson().words)
        assertEquals(
            page,
            lesson()
                .drawing
                ?.path
                ?.toFile()
                ?.readText(),
        )
    }

    @Test
    fun `a drawing by the sync counts once its end is there`() {
        File(synced, "1000.md").writeText("Pull it.")
        val lessons = Lessons(pdf)
        assertNull(lessons.look().single().drawing)
        val file = File(synced, "1000.html")
        for (length in listOf(0, 10, page.length / 2, page.length - 3)) {
            file.writeText(page.take(length))
            assertNull("$length", lessons.look().single().drawing)
        }
        file.writeText(page)
        assertEquals(
            file.toPath(),
            lessons
                .look()
                .single()
                .drawing
                ?.path,
        )
    }

    @Test
    fun `a drawing the sync brings first waits for its words`() {
        File(synced, "1000.html").writeText(page)
        val lessons = Lessons(pdf)
        assertEquals(emptyList<Lesson>(), lessons.look())
        File(synced, "1000.md").writeText("Pull it.")
        assertEquals(
            "1000.html",
            lessons
                .look()
                .single()
                .drawing
                ?.path
                ?.toFile()
                ?.name,
        )
    }

    @Test
    fun `by both ways it is one, and the copy of the app serves until the synced one is whole`() {
        receive(quoted(page))
        val file = File(synced, "1000.html").apply { writeText(page.take(20)) }
        assertEquals(received.lessons.resolve("1000.html"), lesson().drawing?.path)
        file.writeText(page)
        assertEquals(file.toPath(), lesson().drawing?.path)
        assertFalse(
            received.lessons
                .resolve("1000.html")
                .toFile()
                .exists(),
        )
    }

    @Test
    fun `one that is cut off, too big or no text is left out, and the Lesson still comes`() {
        val tooBig = "x".repeat(MAX_DRAWING_BYTES.toInt()) + page
        for (html in listOf(quoted("<p>half"), quoted(tooBig), quoted(""), "null", "[1]", "{}")) {
            assertTrue(receive(html))
            assertEquals("Pull it.", lesson().words)
            assertNull(html.take(20), lesson().drawing)
        }
        assertEquals(emptyList<String>(), log.filter { "passed over" in it })
        File(synced, "1000.html").writeText(tooBig)
        assertNull(lesson().drawing)
    }

    @Test
    fun `only a Lesson has one`() {
        assertTrue(receive(quoted(page), kind = "asked"))
        assertEquals(
            listOf("1000.md"),
            received.asked
                .toFile()
                .list()
                .orEmpty()
                .toList(),
        )
        val questions = temp.newFolder("Week 3.pdf.scratch", "asked")
        File(questions, "2000.html").writeText(page)
        assertEquals(listOf(1000L), AskedQuestions(pdf, received.asked).look().map { it.id })
    }
}
