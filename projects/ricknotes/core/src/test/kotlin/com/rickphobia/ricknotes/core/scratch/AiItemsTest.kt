package com.rickphobia.ricknotes.core.scratch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class AiItemsTest {
    @get:Rule val temp = TemporaryFolder()
    private val record by lazy { File(temp.root, "private/ai-panel.json") }

    // A new one each time, as after a restart or in the other Pane.
    private fun items() = AiItems(record.toPath()) { throw it }

    private fun lesson(id: Long) = Lesson(id, null, null, "Lesson $id")

    private fun reply(
        question: Int,
        number: Int,
        ms: Long,
    ) = Reply(question, number, null, null, "Right.", ms)

    private fun AiItemsSeen.keys() = items.map { it.key }

    @Test
    fun `Lessons and Replies are in one order by time`() {
        val seen = items().list(listOf(lesson(100), lesson(300)), listOf(reply(1, 1, 400), reply(2, 1, 200)))
        assertEquals(listOf("100", "2-1", "300", "1-1"), seen.keys())
    }

    @Test
    fun `a Reply keeps its place when the sync brings its file again with a later time`() {
        val lessons = listOf(lesson(300))
        items().list(lessons, listOf(reply(1, 1, 200)))
        assertEquals(listOf("1-1", "300"), items().list(lessons, listOf(reply(1, 1, 900))).keys())
    }

    @Test
    fun `Replies to one Question stay in their order, whichever came first`() {
        val seen = items().list(listOf(lesson(500)), listOf(reply(1, 1, 600), reply(1, 2, 400), reply(1, 10, 400)))
        assertEquals(listOf("500", "1-1", "1-2", "1-10"), seen.keys())
    }

    @Test
    fun `opens at the first unread item, or else at the newest, also after a restart`() {
        val lessons = listOf(lesson(100), lesson(200), lesson(300))
        assertEquals(0, items().list(lessons, emptyList()).opensAt)
        val seen = items().list(lessons, emptyList(), read = setOf("100"))
        assertEquals(setOf("200", "300"), seen.unread)
        assertEquals(1, items().list(lessons, emptyList()).opensAt)
        assertEquals(2, items().list(lessons, emptyList(), read = setOf("200", "300")).opensAt)
        assertEquals(0, items().list(emptyList(), emptyList()).opensAt)
    }

    @Test
    fun `Replies from before the panel was ever on count as read, later ones don't`() {
        val old = reply(1, 1, 100)
        assertEquals(emptySet<String>(), items().list(emptyList(), listOf(old)).unread)
        assertEquals(setOf("1-2"), items().list(emptyList(), listOf(old, reply(1, 2, 200))).unread)
    }

    @Test
    fun `a damaged record or a full disk never hides the list`() {
        record.apply { parentFile.mkdirs() }.writeText("{")
        assertEquals(listOf("100"), items().list(listOf(lesson(100)), emptyList()).keys())
        val inTheWay = temp.newFile("file")
        val problems = mutableListOf<IOException>()
        val seen = AiItems(File(inTheWay, "ai-panel.json").toPath(), problems::add).list(listOf(lesson(1)), emptyList())
        assertEquals(listOf("1"), seen.keys())
        assertTrue(problems.isNotEmpty())
    }
}
