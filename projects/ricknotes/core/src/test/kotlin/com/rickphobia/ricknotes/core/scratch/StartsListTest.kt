package com.rickphobia.ricknotes.core.scratch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StartsListTest {
    private fun decode(json: String) = StartsList.decode(json.encodeToByteArray())

    private fun entry(
        id: String,
        course: String? = null,
    ) = StartEntry(id, "Title $id", "Circuit Theory", course = course)

    @Test
    fun `every field is read, and one nobody knows is passed over`() {
        val list =
            decode(
                """{"v":1,"new":[],"suggested":[{"id":"due-7","title":"Assignment 2","why":"due Thu 31 Dec",
                "courseName":"Circuit Theory","course":"y1s1/circuit","kind":"due"}],
                "queue":[{"id":1700000000123,"title":"Phasors","courseName":"Circuit Theory"}],
                "courses":[{"id":"EEE105","name":"Circuit Theory","course":"y1s1/circuit"},
                {"id":"EBB113","name":"Materials"}]}""",
            )
        val expected =
            StartsList(
                listOf(StartEntry("due-7", "Assignment 2", "Circuit Theory", "due Thu 31 Dec", "y1s1/circuit")),
                listOf(StartEntry("1700000000123", "Phasors", "Circuit Theory")),
                listOf(StartCourse("EEE105", "Circuit Theory", "y1s1/circuit"), StartCourse("EBB113", "Materials")),
            )
        assertEquals(expected, list)
    }

    @Test
    fun `an entry that can't be read costs only itself`() {
        val list =
            decode(
                """{"v":1,"suggested":"none","queue":[7,null,{"title":"no id"},{"id":"a"},{"id":"b","title":" "},
                {"id":["c"],"title":"C"},{"id":"d","title":"D","why":null,"course":{}},{"id":"d","title":"twice"}]}""",
            )
        assertEquals(StartsList(queue = listOf(StartEntry("d", "D", ""))), list)
    }

    @Test
    fun `what is no such list is none`() {
        for (body in listOf("", "<html>", "[]", "{}", """{"v":2,"queue":[]}""", """{"v":"x"}""", """{"v":1""")) {
            assertNull(body, decode(body))
        }
        assertEquals(StartsList(), decode("""{"v":1}"""))
    }

    @Test
    fun `no more than four suggestions and fifty of the queue`() {
        val many = (1..60).joinToString(",") { """{"id":"$it","title":"T$it","courseName":"C"}""" }
        val list = checkNotNull(decode("""{"v":1,"suggested":[$many],"queue":[$many]}"""))
        assertEquals(listOf(4, 50), listOf(list.suggested.size, list.queue.size))
        assertTrue(list.isQueueFull)
    }

    @Test
    fun `the course he is in comes first, the rest stay in order`() {
        val list = StartsList(queue = listOf(entry("1"), entry("2", "a/x"), entry("3", "a/y"), entry("4", "a/x")))
        assertEquals(listOf("2", "4", "1", "3"), list.startingWith("a/x").queue.map { it.id })
    }

    @Test
    fun `he is asked for a folder only when the receiver can't tell its course`() {
        val list = StartsList(courses = listOf(StartCourse("E1", "One", "a/x"), StartCourse("E2", "Two")))
        assertFalse(list.asksCourse("a/x"))
        assertTrue(list.asksCourse("a/y"))
        assertTrue(list.asksCourse("a/y", entry("1", "a/y")))
        assertFalse("the entry says it", list.asksCourse("a/y", entry("1")))
        assertFalse("an older receiver", StartsList().asksCourse("a/y"))
        assertEquals(listOf("E2", "E1"), list.coursesToAsk.map { it.id })
        assertEquals("One", list.nameOf("a/x"))
    }

    @Test
    fun `typed words are one plain line within the limits`() {
        assertEquals("a b c d", StartWords.typed("a\nb\tc\u2028d"))
        assertNull(StartWords.toSend(" \n "))
        assertEquals("phasors", StartWords.toSend(" phasors "))
        assertEquals(500, StartWords.typed("x".repeat(600)).length)
        assertEquals("no half emoji", 119, StartWords.title("x".repeat(119) + "😀").length)
        assertEquals(120, StartWords.title("x".repeat(118) + "😀" + "x").length)
    }
}
