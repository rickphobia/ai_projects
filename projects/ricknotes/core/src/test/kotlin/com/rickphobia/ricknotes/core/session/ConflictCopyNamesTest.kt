package com.rickphobia.ricknotes.core.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

// 2026-12-01 10:00:00 UTC.
private const val DEC_1_MS = 1_796_119_200_000L

class ConflictCopyNamesTest {
    @get:Rule val folder = TemporaryFolder()

    private fun file(name: String): Path = folder.root.toPath().resolve(name)

    private fun bytes(name: String) = name.toByteArray(Charsets.UTF_8).size

    // A copy name fits when its hidden temporary file, "." + name + ".tmp", fits 255 bytes.
    private fun fits(name: String) = bytes(".$name.tmp") <= 255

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

    @Test
    fun `a name too long for a copy is cut to fit, and its copy is found for it`() {
        val ink = "a".repeat(213) + ".pdf.ink.json"

        val copy = ConflictCopyNames.free(file(ink), DEC_1_MS).fileName.toString()

        assertEquals(226, bytes(ink))
        assertTrue(copy, fits(copy))
        assertTrue(copy.startsWith("a".repeat(100)))
        assertTrue(copy.endsWith(".2026-12-01_10.00.00.ricknotes.old"))
        assertTrue(ConflictCopyNames.isCopyOf(ink, copy))
    }

    @Test
    fun `a long name is cut between characters, never inside one`() {
        // 3 bytes each in UTF-8: 75 of them make 225 bytes.
        val ink = "數".repeat(75) + ".pdf.ink.json"

        val copy = ConflictCopyNames.free(file(ink), DEC_1_MS).fileName.toString()

        assertTrue(copy, fits(copy))
        assertFalse(copy.contains('�'))
        assertTrue(copy.startsWith("數".repeat(50)))
        assertTrue(ConflictCopyNames.isCopyOf(ink, copy))
    }

    @Test
    fun `two long names that start alike get copies of their own`() {
        val first = "a".repeat(230) + " 1.pdf.ink.json"
        val second = "a".repeat(230) + " 2.pdf.ink.json"

        val firstCopy = ConflictCopyNames.free(file(first), DEC_1_MS).fileName.toString()
        val secondCopy = ConflictCopyNames.free(file(second), DEC_1_MS).fileName.toString()

        assertNotEquals(firstCopy, secondCopy)
        assertTrue(ConflictCopyNames.isCopyOf(first, firstCopy))
        assertFalse(ConflictCopyNames.isCopyOf(second, firstCopy))
        assertFalse(ConflictCopyNames.isCopyOf(first, secondCopy))
    }

    @Test
    fun `a second copy of a long name in the same second gets -2 and still fits`() {
        val ink = "a".repeat(213) + ".pdf.ink.json"
        val taken = ConflictCopyNames.free(file(ink), DEC_1_MS)
        Files.write(taken, byteArrayOf(1))

        val second = ConflictCopyNames.free(file(ink), DEC_1_MS).fileName.toString()

        assertNotEquals(taken.fileName.toString(), second)
        assertTrue(second.endsWith("-2.ricknotes.old"))
        assertTrue(second, fits(second))
        assertTrue(ConflictCopyNames.isCopyOf(ink, second))
    }

    @Test
    fun `a copy renamed with its file keeps its form, cut to fit when the new name is long`() {
        val longInk = "b".repeat(220) + ".pdf.ink.json"
        val shortCopy = "tuto3.pdf.ink.json.2026-12-01_10.00.00.ricknotes.old"

        val longCopy = checkNotNull(ConflictCopyNames.renamed(shortCopy, "tuto3.pdf.ink.json", longInk))

        assertTrue(longCopy, fits(longCopy))
        assertTrue(ConflictCopyNames.isCopyOf(longInk, longCopy))
        assertEquals(shortCopy, ConflictCopyNames.renamed(longCopy, longInk, "tuto3.pdf.ink.json"))
        assertEquals(
            "Tutorial 3.pdf.ink.json.2026-11-23_23.34.39.foldersync.old",
            ConflictCopyNames.renamed(
                "tuto3.pdf.ink.json.2026-11-23_23.34.39.foldersync.old",
                "tuto3.pdf.ink.json",
                "Tutorial 3.pdf.ink.json",
            ),
        )
        assertNull(ConflictCopyNames.renamed("other.pdf.ink (1).json", "tuto3.pdf.ink.json", longInk))
    }
}
