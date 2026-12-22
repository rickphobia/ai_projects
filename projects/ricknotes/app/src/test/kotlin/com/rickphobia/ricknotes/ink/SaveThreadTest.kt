package com.rickphobia.ricknotes.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveThreadTest {
    private val logged = mutableListOf<Pair<String, Throwable>>()

    // Runs the task as the save thread does; a throw out of run() would fail the test.
    private fun run(task: () -> Unit) = reportingFailures(task) { message, error -> logged.add(message to error) }.run()

    private fun encodeBigDocument(): Nothing = throw OutOfMemoryError("big document")

    @Test
    fun `an Error in a save task is logged once, with its whole stack trace, and not thrown`() {
        run { encodeBigDocument() }

        val (message, error) = logged.single()
        assertTrue(error is OutOfMemoryError)
        assertTrue(message, message.startsWith("save thread failed on ${Thread.currentThread().name}\n"))
        assertTrue(message, message.contains("java.lang.OutOfMemoryError: big document"))
        assertTrue(message, message.contains("at com.rickphobia.ricknotes.ink.SaveThreadTest.encodeBigDocument"))
    }

    @Test
    fun `an exception in a save task is logged once and not thrown`() {
        val error = IllegalStateException("bug")

        run { throw error }

        assertSame(error, logged.single().second)
    }

    @Test
    fun `a task that works logs nothing`() {
        var ran = false

        run { ran = true }

        assertEquals(true, ran)
        assertEquals(emptyList<Pair<String, Throwable>>(), logged)
    }
}
