package com.rickphobia.ricknotes.core.studyfolder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.nio.file.Files

class ScratchTreeTest {
    @get:Rule val temp = TemporaryFolder()
    private val root get() = temp.root.toPath()
    private val edits get() = TreeEdits(root)

    @Test
    fun `existing folder name rules and relative paths`() {
        val bad =
            listOf(
                "",
                "  ",
                ".",
                "..",
                "a/b",
                "a\\b",
                "a\u0000b",
                ".versions",
                "x.assets",
                "_revision_log",
                "_ricknotes",
            )
        for (name in bad) {
            assertThrows(TreeEditRefused::class.java) { edits.newFolder("", name) }
        }
        for (name in listOf("~", "two words", "last\n", "ordinary.scratch")) {
            assertEquals(name.trim(), edits.newFolder("", name))
        }
        temp.newFolder("a", "b")
        Files.createSymbolicLink(root.resolve("link"), root.resolve("a/b"))
        assertThrows(TreeEditRefused::class.java) { edits.newFolder("link", "x") }
        assertThrows(TreeEditRefused::class.java) { edits.moveDocument("gone.pdf", "a") }
        assertEquals("link/../x", edits.newFolder("link/..", "x"))
        assertTrue(Files.isDirectory(root.resolve("a/x")))
        temp.newFile("damaged.pdf.ink.json").writeText("{")
        assertTrue(tree().any { it is TreeNode.OrphanedInk })
    }

    private fun tree() = StudyFolder(root).listTree { _, error -> throw error }.children

    @Test
    fun `only scratch companions are hidden and reserved`() {
        temp.newFolder("My notes.PDF.scratch").resolve("inside.pdf").createNewFile()
        temp.newFolder("ordinary.scratch")
        assertEquals(listOf("ordinary.scratch"), tree().map { it.name })
        assertThrows(TreeEditRefused::class.java) { edits.newFolder("", "a.pdf.scratch") }
        assertThrows(TreeEditRefused::class.java) { edits.renameFolder("ordinary.scratch", "a.pdf.scratch") }
    }

    @Test
    fun `rename then move carries the entire pad`() {
        temp.newFile("a.pdf")
        temp.newFolder("a.pdf.scratch", "sent").resolve("1-5.json").writeText("sent")
        temp.newFolder("course")
        val renamed = edits.renameDocument("a.pdf", "two words")
        val moved = edits.moveDocument(renamed, "course")
        assertEquals("sent", root.resolve("$moved.scratch/sent/1-5.json").toFile().readText())
        assertFalse(Files.exists(root.resolve("a.pdf.scratch")))
    }

    @Test
    fun `failure at PDF moves scratch back for rename and move`() {
        temp.newFile("a.pdf")
        temp.newFolder("course")
        val pad = temp.newFolder("a.pdf.scratch").toPath()
        val moved = mutableListOf<String>()
        val failing =
            TreeEdits(root, mover = { from, to ->
                if (from.fileName.toString() == "a.pdf") throw IOException("failed")
                Files.move(from, to)
                moved.add(root.relativize(to).toString())
            })
        assertThrows(TreeEditFailed::class.java) { failing.renameDocument("a.pdf", "b") }
        assertThrows(TreeEditFailed::class.java) { failing.moveDocument("a.pdf", "course") }
        assertEquals(listOf("b.pdf.scratch", "a.pdf.scratch", "course/a.pdf.scratch", "a.pdf.scratch"), moved)
        assertTrue(Files.isDirectory(pad))
    }

    @Test
    fun `a linked pad refuses the rename without moving the Document`() {
        temp.newFile("a.pdf")
        Files.createSymbolicLink(root.resolve("a.pdf.scratch"), temp.newFolder("other").toPath())
        assertThrows(TreeEditRefused::class.java) { edits.renameDocument("a.pdf", "b") }
        assertTrue(Files.exists(root.resolve("a.pdf")))
    }

    @Test
    fun `linking orphaned ink carries scratch and refuses a collision`() {
        temp.newFile("a.pdf.ink.json")
        temp.newFolder("a.pdf.scratch")
        temp.newFile("b.pdf")
        temp.newFolder("b.pdf.scratch")
        assertThrows(TreeEditRefused::class.java) { edits.linkOrphanedInk("a.pdf", "b.pdf") }
        temp.newFile("c.pdf")
        edits.linkOrphanedInk("a.pdf", "c.pdf")
        assertTrue(Files.isDirectory(root.resolve("c.pdf.scratch")))
    }
}
