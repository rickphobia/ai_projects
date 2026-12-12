package com.rickphobia.ricknotes.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SaveThreadTest {
    private val logged = mutableListOf<Throwable>()
    private val crashes = mutableListOf<Throwable>()

    private fun run(task: () -> Unit) = reportingFailures(task, { _, error -> logged.add(error) }, crashes::add).run()

    @Test
    fun `an Error in a save task is logged and handed to the crash recorder, not thrown into the executor`() {
        val error = OutOfMemoryError("big document")

        run { throw error }

        assertSame(error, logged.single())
        assertSame(error, crashes.single())
    }

    @Test
    fun `an exception in a save task is logged and handed to the crash recorder`() {
        val error = IllegalStateException("bug")

        run { throw error }

        assertSame(error, logged.single())
        assertSame(error, crashes.single())
    }

    @Test
    fun `a task that works reports nothing`() {
        var ran = false

        run { ran = true }

        assertEquals(true, ran)
        assertEquals(emptyList<Throwable>(), logged + crashes)
    }
}
