package com.rickphobia.ricknotes.export

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files

class SaveCopyTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `suggested name uses the same document stem as Send to`() {
        listOf("", "   ", "~", "../Notes.pdf", "Week 3.PDF", "Notes\n.pdf", "end.pdf\n").forEach { path ->
            val pdf = File(path)
            assertEquals("${pdf.nameWithoutExtension} (with ink).pdf", copyName(pdf))
        }
    }

    @Test
    fun `bare bytes pass through unchanged even for damaged files and unusual paths`() {
        val root = folder.root.toPath()
        val child = Files.createDirectories(root.resolve("real/child"))
        val link = Files.createSymbolicLink(root.resolve("link"), child)
        val file = link.resolve("../Week 3.pdf\n").toFile()
        val bytes = "%PDF-damaged".toByteArray()
        file.writeBytes(bytes)
        val output = ByteArrayOutputStream()
        saveCopy(file) { output }
        assertArrayEquals(bytes, output.toByteArray())
    }

    @Test
    fun `missing source and provider failures are save errors`() {
        val file = folder.newFile()
        val broken =
            object : ByteArrayOutputStream() {
                override fun close(): Unit = throw IOException()
            }
        listOf<() -> ByteArrayOutputStream?>({ null }, { throw SecurityException() }, { broken }).forEach { open ->
            assertEquals(ExportStep.SAVE, assertThrows(ExportFailed::class.java) { saveCopy(file, open) }.step)
        }
        val missing = File(folder.root, "missing")
        assertEquals(ExportStep.SAVE, assertThrows(ExportFailed::class.java) { saveCopy(missing) { broken } }.step)
    }
}
