package com.rickphobia.ricknotes.core.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Path

// 2026-12-01 10:00:00 UTC.
private const val DEC_1_MS = 1_796_119_200_000L

class ConflictCopyNamesTest {
    @get:Rule val folder = TemporaryFolder()

    private fun file(name: String): Path = folder.root.toPath().resolve(name)

    @Test
    fun `the app's copy of a short name is the name, the UTC time and ricknotes old`() {
        val copy = ConflictCopyNames.free(file("Week 1.pdf.ink.json"), DEC_1_MS)

        assertEquals("Week 1.pdf.ink.json.2026-12-01_10.00.00.ricknotes.old", copy.fileName.toString())
    }

    @Test
    fun `a copy of each form is found for its own file only`() {
        val ink = "Week 1.pdf.ink.json"
        val copies =
            listOf(
                "Week 1.pdf.ink.json.2026-12-01_10.00.00.ricknotes.old",
                "Week 1.pdf.ink.json.2026-12-01_10.00.00-2.ricknotes.old",
                "Week 1.pdf.ink.json.2026-11-23_23.34.39.foldersync.old",
                "Week 1.pdf.ink (1).json",
                "Week 1.pdf.ink (12).json",
            )
        val notCopies =
            listOf(
                ink,
                ".Week 1.pdf.ink.json.tmp",
                "Week 1.pdf",
                "Week 1.pdf.ink.pdf",
                "Week 1.pdf.ink.pdf.ink.json",
                "Week 10.pdf.ink.json.2026-12-01_10.00.00.ricknotes.old",
                "Week 1.pdf.ink-notes.pdf.ink.json.2026-12-01_10.00.00.ricknotes.old",
                "Week 1.pdf.ink-notes.pdf.ink.json.2026-12-01_10.00.00.foldersync.old",
                "Week 1.pdf.ink.json.notes.pdf.ink.json.2026-12-01_10.00.00.ricknotes.old",
                "Week 1.pdf.ink (1).pdf.ink (1).json",
                "Week 1.pdf.ink.json.2026-12-01_10.00.00-1.ricknotes.old",
                "Week 1.pdf.ink.json.2026-12-01.ricknotes.old",
                "Week 1.pdf.ink.json.old",
            )

        copies.forEach { assertTrue(it, ConflictCopyNames.isCopyOf(ink, it)) }
        notCopies.forEach { assertFalse(it, ConflictCopyNames.isCopyOf(ink, it)) }
    }
}
