package com.rickphobia.ricknotes.start

import com.rickphobia.ricknotes.core.scratch.LastStart
import com.rickphobia.ricknotes.core.scratch.QueueWish
import com.rickphobia.ricknotes.core.scratch.Start
import com.rickphobia.ricknotes.core.scratch.StartCourse
import com.rickphobia.ricknotes.core.scratch.StartEntry
import com.rickphobia.ricknotes.core.scratch.StartsList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StartWishTest {
    private val list = StartsList(courses = listOf(StartCourse("E1", "One", "a/x"), StartCourse("E2", "Two")))
    private val here = setOf("a/x", "a/y")

    private fun StartWish.asks() = question(list, here::contains)

    @Test
    fun `each question is asked once, in turn`() {
        val last = LastStart("a/x/n.pdf", "a/x", 1)
        val wish = StartWish(null, words = "nodes", again = last)
        assertEquals(StartQuestion.WhichFolder(null), wish.asks())
        assertEquals(StartQuestion.WhichCourse("a/y"), wish.copy(course = "a/y").asks())
        val known = wish.copy(course = "a/y", courseId = "E2")
        assertEquals(StartQuestion.Again(last), known.asks())
        assertNull(known.copy(again = null).asks())
        assertNull("a known folder", StartWish("a/x").asks())
    }

    @Test
    fun `an entry of a folder that isn't on this tablet asks for one`() {
        val nowhere = StartEntry("1", "T", "Two")
        assertEquals(StartQuestion.WhichFolder(nowhere), StartWish(nowhere.course, entry = nowhere).asks())
        assertNull("the entry says the course", StartWish("a/y", entry = nowhere).asks())
        val renamed = StartEntry("2", "T", "One", course = "a/old")
        assertEquals(StartQuestion.WhichFolder(renamed), StartWish(renamed.course, entry = renamed).asks())
        assertEquals(StartQuestion.WhichCourse("a/y"), StartWish("a/y", entry = renamed).asks())
    }

    @Test
    fun `it goes out as a Start or an entry`() {
        val picked = StartWish("a/x", entry = StartEntry("7", "T", "One", course = "a/x"))
        assertEquals(Start("a/x/n.pdf", "a/x", pick = "7"), picked.start("a/x/n.pdf"))
        val typed = StartWish("a/x", words = "w", courseId = "E1")
        assertEquals(Start("n", "a/x", words = "w", courseId = "E1"), typed.start("n"))
        val file = StartWish("a/x", about = "a/x/w1/lec 1.pdf", forQueue = true)
        assertEquals(QueueWish("lec 1", "a/x", about = "a/x/w1/lec 1.pdf"), file.queued())
        val long = StartWish("a/x", words = "x".repeat(300), forQueue = true).queued()
        assertEquals(120 to 300, long.title.length to long.words?.length)
    }
}
