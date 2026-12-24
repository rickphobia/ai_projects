package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** A Start waits as a Next does. The other kinds are in [AwaitedAnswersTest] and [AwaitedEndsTest]. */
internal class AwaitedStartTest : AwaitedAnswersSetup() {
    @Test
    fun `a Start ends with the first question or Lesson`() {
        arrive("lessons", "3")
        for ((folder, id) in listOf("asked" to "5", "lessons" to "6")) {
            tap("start")
            assertEquals(Waiting.SENT, says())
            arrive("replies", "1-$id")
            assertEquals("a marking is no answer to it", Waiting.SENT, says())
            arrive(folder, id)
            assertNull(says())
        }
    }

    @Test
    fun `it says what the receiver tells of it`() {
        val start = tap("start")
        assertEquals(TapState.RECEIVED, answers.startState(start.timestamp))
        tell(start to TapState.WORKING)
        assertEquals(Waiting.WORKING, says())
        assertEquals(TapState.WORKING, answers.startState(start.timestamp))
        tell(start to TapState.NO_CHAT)
        assertEquals(Waiting.NO_CHAT, says())
        tell(start to TapState.ANSWERED)
        assertNull(says())
        assertNull(answers.startState(start.timestamp))
    }

    @Test
    fun `a new Start takes the last one's place, and an Ask after it keeps its own Lesson`() {
        tap("start")
        val start = tap("start")
        assertEquals(start to 0, shown() to answers.line()?.more)
        val ask = tap("ask", pageNumber = 3)
        arrive("lessons", "10")
        assertEquals("the Start was first", ask to 0, shown() to answers.line()?.more)
        arrive("lessons", "20")
        assertNull(shown())
    }

    @Test
    fun `a file written before there were Starts still loads`() {
        Files.createDirectories(received.waitingRecord.parent)
        val kept = """[{"kind":"done","timestamp":$TAP_MS,"questionId":1,"pageNumber":null,"way":"SENT"}]"""
        Files.write(received.waitingRecord, kept.encodeToByteArray())
        assertEquals(Waiting.SENT, says())
        assertTrue(troubles.isEmpty())
    }

    @Test
    fun `another Start asks first only while the last is on its way`() {
        val last = LastStart("a/x/n.pdf", "a/x", 1_000)
        val soon = 1_000 + LastStart.ON_ITS_WAY_MS - 1
        assertTrue(last.asksFirst("a/x", soon, TapState.RECEIVED))
        assertTrue(last.asksFirst("a/y", soon, TapState.RECEIVED))
        assertTrue(last.asksFirst("a/x", soon, TapState.WORKING))
        assertFalse("a chat has it", last.asksFirst("a/y", soon, TapState.WORKING))
        assertFalse(last.asksFirst("a/x", soon, TapState.NO_CHAT))
        assertFalse("answered", last.asksFirst("a/x", soon, null))
        assertFalse(last.asksFirst("a/x", soon + 1, TapState.RECEIVED))
    }

    @Test
    fun `the last Start is kept, and a broken one is none`() {
        val stored = mutableMapOf<String, String>()
        val source = SettingsSource(stored::get)
        assertNull(LastStart.load(source))
        val last = LastStart("a/x/n.pdf", "a/x", 1_000)
        LastStart.save(SettingsStore(stored::set), last)
        assertEquals(last, LastStart.load(source))
        stored.replaceAll { _, _ -> "{" }
        assertNull(LastStart.load(source))
    }
}
