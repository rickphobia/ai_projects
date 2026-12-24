package com.rickphobia.ricknotes.core.scratch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A Stop waits for the last Lesson, a Back as a Next does. */
internal class AwaitedStopTest : AwaitedAnswersSetup() {
    @Test
    fun `a Stop ends with a Lesson, not with a question or the marking`() {
        val stop = tap(STOP)
        arrive("asked", "5")
        arrive("replies", "1-1")
        assertEquals(stop, shown())
        tell(stop to TapState.WORKING)
        assertEquals(Waiting.WORKING, says())
        arrive("lessons", "6")
        assertNull(says())
    }

    @Test
    fun `a Back ends with the first question or Lesson`() {
        arrive("lessons", "3")
        for ((folder, id) in listOf("asked" to "5", "lessons" to "6")) {
            tap(BACK)
            assertEquals(Waiting.SENT, says())
            arrive(folder, id)
            assertNull(says())
        }
    }

    @Test
    fun `the Lesson an Ask still waits for leaves the Stop waiting`() {
        tap("ask", pageNumber = 3)
        val stop = tap(STOP)
        arrive("lessons", "10")
        assertEquals(stop to 0, shown() to answers.line()?.more)
        arrive("lessons", "20")
        assertNull(shown())
    }

    @Test
    fun `a Stop that couldn't be sent gives way to the next one only`() {
        tap(STOP, way = SendWay.FAILED)
        tap(NEXT)
        assertEquals(1, answers.line()?.more)
        tap(STOP)
        assertEquals(1, answers.line()?.more)
    }
}
