package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.inkfile.Chapter
import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.inkfile.InkFileCodec
import com.rickphobia.ricknotes.core.inkfile.InkPage
import com.rickphobia.ricknotes.core.session.ChapterIndex
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.DocumentSession
import com.rickphobia.ricknotes.core.session.Scheduled
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

/** Which Documents have the bar above their pages, from what their Ink file holds. */
class ChapterBarTest {
    @get:Rule val folder = TemporaryFolder()

    private val pdf by lazy { folder.newFile("notes.pdf").toPath() }
    private val second = InkPage(PageId("inserted-a"), PageBackground.LINED)
    private val lecture = InkFile.empty(1).let { it.copy(pages = it.pages + second) }
    private val notebook = lecture.copy(notebook = PageBackground.LINED)
    private val one = Chapter("Circuits", notebook.pages.first().id)
    private val two = Chapter("Mesh", second.id)

    private val stopped =
        object : Clock {
            override fun nowMs() = 0L

            override fun schedule(
                delayMs: Long,
                task: () -> Unit,
            ) = Scheduled {}
        }

    private fun open(file: InkFile): DocumentSession {
        Files.writeString(pdf.resolveSibling("notes.pdf.ink.json"), InkFileCodec.encode(file))
        return DocumentSession.open(pdf, 1, stopped)
    }

    private fun DocumentSession.hasBar(): Boolean {
        val shown = ChapterPlaces().show(ChapterIndex(pages.map { it.id }, chapters), pages.size)
        return shown.hasBar(notebook != null, readOnly)
    }

    @Test
    fun `a Notebook has the bar with one Chapter stored, none, or two`() {
        assertTrue("one", open(notebook.copy(chapters = listOf(one))).hasBar())
        assertTrue("none", open(notebook).hasBar())
        assertTrue("two", open(notebook.copy(chapters = listOf(one, two))).hasBar())
    }

    @Test
    fun `a Notebook whose Chapters can't be used has the bar, on Chapter 1`() {
        val session = open(notebook.copy(chapters = listOf(one, two.copy(firstPage = PageId("gone")))))
        assertTrue(session.hasBar())
        assertEquals("Chapter 1", session.chapters.single().name)
    }

    @Test
    fun `a read-only Notebook has the bar only with another Chapter to go to`() {
        Files.writeString(pdf.resolveSibling("notes.pdf.ink.json.2026-12-22_10.00.00.foldersync.old"), "{}")
        assertTrue(open(notebook).readOnly)
        assertFalse("one", open(notebook).hasBar())
        assertTrue("two", open(notebook.copy(chapters = listOf(one, two))).hasBar())
    }

    @Test
    fun `a lecture PDF has no bar`() {
        assertFalse(open(lecture).hasBar())
    }

    @Test
    fun `a Chapter can be renamed only when there is another, and never while read-only`() {
        val lone = ShownChapter(0, count = 1, 0..1, ChapterPosition(0, 1f))
        assertFalse(lone.canRename(readOnly = false))
        val oneOfTwo = ShownChapter(0, count = 2, 0..0, ChapterPosition(0, 1f))
        assertTrue(oneOfTwo.canRename(readOnly = false))
        assertFalse(oneOfTwo.canRename(readOnly = true))
    }
}
