package com.rickphobia.ricknotes.core.scratch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class AwaitedEndsTest : AwaitedAnswersSetup() {
    @Test
    fun `a new Reply to the Question ends it, by the receiver or by the sync`() {
        for (direct in listOf(true, false)) {
            val question = if (direct) 1 else 2
            arrive("replies", "$question-1", direct)
            for (kind in listOf("done", "stuck", "ask")) tap(kind, question)
            arrive("replies", "9-9", direct)
            arrive("lessons", "1", direct = true)
            assertEquals("that is of another Question", Waiting.SENT, says())
            arrive("replies", "$question-2", direct)
            assertNull(says())
        }
    }

    @Test
    fun `the same Reply by the sync as well is nothing new`() {
        arrive("replies", "1-1", direct = true)
        tap("done", 1)
        arrive("replies", "1-1")
        assertEquals(Waiting.SENT, says())
    }

    @Test
    fun `a Next ends with a question or a Lesson, however far apart the clocks are`() {
        for ((folder, id) in listOf(
            "asked" to 5_000L,
            "lessons" to 6_000L,
            "asked" to TAP_MS * 2,
            "lessons" to TAP_MS * 3,
        )) {
            tap("next")
            arrive("replies", "1-$id".take(9))
            assertEquals("a marking is no answer to it", Waiting.SENT, says())
            arrive(folder, "$id")
            assertNull(says())
        }
    }

    @Test
    fun `a Lesson for an Ask isn't the Next's, and the other way round`() {
        val ask = tap("ask", pageNumber = 3)
        val next = tap("next")
        arrive("lessons", "10")
        assertEquals(next to 0, shown() to answers.line()?.more)
        restart()
        assertEquals("not at a later look either", next, shown())
        arrive("lessons", "20")
        assertNull(shown())

        tap("next")
        tap("next")
        val second = tap("ask", questionId = 1)
        arrive("lessons", "30")
        assertEquals("one does for both Nexts", second to 0, shown() to answers.line()?.more)
        arrive("lessons", "40")
        assertNull(shown())
        assertTrue(ask != second)
    }

    @Test
    fun `an Ask tapped away or answered still takes its own Lesson`() {
        answers.hide(tap("ask", pageNumber = 3))
        val next = tap("next")
        arrive("lessons", "10")
        assertEquals(next, shown())
        val ask = tap("ask", pageNumber = 3)
        val later = tap("next")
        arrive("asked", "15")
        tell(ask to TapState.ANSWERED)
        arrive("lessons", "20")
        assertNull("the question was for both Nexts, the state for the Ask", shown())
        assertTrue(later != next)
    }

    @Test
    fun `one answer to two Asks ends both`() {
        val asks = List(2) { tap("ask", pageNumber = 3) }
        arrive("lessons", "10")
        assertEquals("by the Lesson alone it is one of them", asks.last(), shown())
        val both = asks.map { it to TapState.ANSWERED }.toTypedArray()
        tell(*both)
        assertNull(shown())
        val again = List(2) { tap("ask", pageNumber = 3) to TapState.ANSWERED }.toTypedArray()
        tell(*again)
        arrive("lessons", "20")
        assertNull(shown())
    }

    @Test
    fun `of several on one Question the receiver says which one a Reply answers`() {
        val done = tap("done", 1)
        val ask = tap("ask", 1)
        tell(done to TapState.WORKING, ask to TapState.RECEIVED, replies = mapOf(1 to 1))
        assertEquals(ask to 0, shown() to answers.line()?.more)
        tell(ask to TapState.RECEIVED, replies = mapOf(1 to 2))
        assertNull("alone, the Reply is its own, whatever the state says", shown())
    }

    @Test
    fun `without that, one Reply ends them all`() {
        tap("done", 1)
        tap("done", 1)
        answers.coming(mapOf(1 to 1), null)
        arrive("replies", "1-1", direct = true)
        answers.answered(null)
        assertNull(shown())

        val done = tap("done", 1)
        val ask = tap("ask", 1)
        tell(done to TapState.RECEIVED, ask to TapState.RECEIVED)
        arrive("replies", "1-2")
        assertNull("it came by the sync", shown())
    }
}
