package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.export.ExportPlan
import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.inkfile.Chapter
import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.inkfile.InkFileCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class DocumentSessionChaptersTest {
    @get:Rule val folder = TemporaryFolder()

    private val pdf by lazy { folder.newFile("notes.pdf").toPath() }
    private val original = InkFile.empty(1).copy(notebook = PageBackground.LINED)
    private val first = original.pages.single()

    private fun open() = DocumentSession.open(pdf, 1, FakeClock())

    private fun notebook(file: InkFile = original): DocumentSession {
        Files.writeString(pdf.resolveSibling("notes.pdf.ink.json"), InkFileCodec.encode(file))
        return open()
    }

    @Test
    fun `an Entry still locates its saved page after earlier Chapters grow`() {
        val session = notebook()
        val second = session.addChapter()
        val marked = session.addChapter()
        session.addNotebookPage(second.id)
        session.saveNow()
        assertEquals(3, DocumentSession.savedPageIndex(pdf, marked.id))
    }

    @Test
    fun `page IDs find their Chapter even after its first page is removed`() {
        val session = notebook()
        val start = session.addChapter()
        val inserted = session.addNotebookPage(start.id)
        val third = session.addChapter()

        fun locate() = ChapterIndex(session.pages.map { it.id }, session.chapters)

        assertEquals(1, locate().chapterFor(inserted.id))
        assertTrue(session.removePage(start.id))
        val changed = locate()
        assertEquals(null, changed.chapterFor(start.id))
        assertEquals(0, changed.chapterFor(first.id))
        assertEquals(1, changed.chapterFor(inserted.id))
        assertEquals(2, changed.chapterFor(third.id))
    }

    @Test
    fun `renaming a Chapter saves its name and takes one undo step`() {
        val session = notebook()
        val second = session.addChapter()
        assertTrue(session.renameChapter(second.id, "Circuits"))
        assertFalse(session.renameChapter(second.id, "Circuits"))
        assertTrue(session.undo())
        assertEquals("Chapter 2", session.chapters.last().name)
        assertTrue(session.redo())
        session.saveNow()
        assertEquals(Chapter("Circuits", second.id), open().chapters.last())
    }

    @Test
    fun `an older Notebook gains its second Chapter and matching paper as one saved undo step`() {
        val session = notebook()
        val one = Chapter("Chapter 1", first.id)
        assertEquals(listOf(one), session.chapters)
        val page = session.addChapter()
        assertEquals(PageBackground.LINED, page.background)
        assertEquals(listOf(one, Chapter("Chapter 2", page.id)), session.chapters)
        assertTrue(session.undo())
        assertEquals(listOf(first), session.pages)
        assertEquals(listOf(one), session.chapters)
        assertFalse(session.canUndo)
        assertTrue(session.redo())
        session.saveNow()
        val reopened = open()
        assertEquals(listOf(first, page), reopened.pages)
        assertEquals(listOf(one, Chapter("Chapter 2", page.id)), reopened.chapters)
    }

    @Test
    fun `removing a first page promotes its successor but never empties the Chapter`() {
        val session = notebook()
        val start = session.addChapter()
        val next = session.insertPageAfter(start.id, PageBackground.GRID)
        val third = session.addChapter()
        assertTrue(session.removePage(start.id))
        assertEquals(next.id, session.chapters[1].firstPage)
        assertFalse(session.removePage(next.id))
        assertFalse(session.removePage(third.id))
        assertTrue(session.undo())
        assertEquals(start.id, session.chapters[1].firstPage)
        assertEquals(listOf(first, start, next, third), session.pages)
        assertTrue(session.redo())
        assertEquals(listOf(first, next, third), session.pages)
        assertEquals(next.id, session.chapters[1].firstPage)
    }

    @Test
    fun `Add page ends the chosen Chapter and Export sees identical pages with or without Chapters`() {
        val session = notebook()
        val second = session.addChapter()
        val extra = session.addNotebookPage(first.id)
        assertEquals(listOf(first, extra, second), session.pages)
        assertTrue(session.undo())
        assertEquals(listOf(first, second), session.pages)
        assertTrue(session.redo())
        val grid = session.insertPageAfter(extra.id, PageBackground.GRID)
        val ordered = listOf(first, extra, grid, second)
        assertEquals(ordered, session.pages)
        val split = ExportPlan.of(session.snapshot(), inkWanted = true)
        val continuous = notebook(original.copy(pages = ordered))
        assertEquals(ExportPlan.of(continuous.snapshot(), inkWanted = true), split)
        assertEquals(4, (split as ExportPlan.WithInk).pages.size)
    }

    @Test
    fun `lecture PDFs reject Chapter actions and identify the Document`() {
        val lecture = open()
        val error = assertThrows(IllegalStateException::class.java) { lecture.addChapter() }
        assertTrue(error.message.orEmpty().contains("notes.pdf"))
        assertTrue(error.message.orEmpty().contains("Notebook"))
        assertFalse(lecture.canUndo)
    }
}
