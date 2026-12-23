package com.rickphobia.ricknotes.core.session

import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class InkFileNotReadTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `an Ink file that is there but gives an I-O error opens read-only and is left alone`() {
        val pdf = folder.newFile("Week 1.pdf").toPath()
        // Reading a folder fails as a bad disk does.
        val inkFile = Files.createDirectory(pdf.resolveSibling("Week 1.pdf.ink.json"))

        val session = DocumentSession.open(pdf, 3, FakeClock())

        assertTrue(session.readOnly)
        assertTrue(session.warnings.single() is SessionWarning.InkFileUnreadable)
        assertThrows(IllegalStateException::class.java) { session.hideNotMistakes(emptySet()) }
        session.saveNow()
        assertTrue(Files.isDirectory(inkFile))
    }
}
