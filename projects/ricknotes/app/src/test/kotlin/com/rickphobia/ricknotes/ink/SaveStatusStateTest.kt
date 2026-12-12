package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.core.session.VersionFailed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.io.IOException

class SaveStatusStateTest {
    @Test
    fun `a failed Version is logged as an error`() {
        val logged = mutableListOf<Pair<String, Throwable?>>()
        val state = SaveStatusState("chapter 3.pdf") { message, error -> logged.add(message to error) }
        val failure = VersionFailed("chapter 3.pdf.ink", IOException("disk full"))

        state.versionFailed(failure)

        assertEquals(1, logged.size)
        assertEquals("couldn't take a Version of chapter 3.pdf.ink; the save goes on", logged.single().first)
        assertSame(failure, logged.single().second)
    }
}
