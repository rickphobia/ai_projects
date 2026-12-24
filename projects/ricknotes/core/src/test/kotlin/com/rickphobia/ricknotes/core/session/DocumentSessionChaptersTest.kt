package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.export.ExportPlan
import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.inkfile.Chapter
import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.inkfile.InkFileCodec
import com.rickphobia.ricknotes.core.inkfile.InkPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class DocumentSessionChaptersTest {
    @get:Rule val folder = TemporaryFolder()

    private val pdf by lazy { folder.newFile("notes.pdf").toPath() }
    private val inkFile by lazy { pdf.resolveSibling("notes.pdf.ink.json") }
    private val original = InkFile.empty(1).copy(notebook = PageBackground.LINED)
    private val first = original.pages.single()

    private fun open() = DocumentSession.open(pdf, 1, FakeClock())

    private fun notebook(file: InkFile = original): DocumentSession {
        Files.writeString(inkFile, InkFileCodec.encode(file))
        return open()
    }

    private fun savedFile() = InkFileCodec.decode(Files.readString(inkFile), "notes.pdf.ink.json")

    private fun stroke(
        id: String,
        page: PageId,
    ): Stroke {
        val points = listOf(StrokePoint(1f, 2f, 0.5f, 0))
        return Stroke(StrokeId(id), page, Tool.PEN, 0xFF000000.toInt(), 1.5f, 1_760_000_000_000, points)
    }

    @Test
    fun `an Entry still locates its saved page after earlier Chapters grow`() {
        val session = notebook()
        val second = session.addChapter()
        val marked = session.addChapter()
        session.addNotebookPage(listOf(second.id))
        session.saveNow()
        assertEquals(3, DocumentSession.savedPageIndex(pdf, marked.id))
    }

    @Test
    fun `an Entry's page that was removed, never was there, or has no Ink file yet isn't located`() {
        assertNull(DocumentSession.savedPageIndex(pdf, first.id))
        val session = notebook()
        val removed = session.addChapter()
        session.addNotebookPage(listOf(removed.id))
        assertTrue(session.removePage(removed.id))
        session.saveNow()
        assertNull(DocumentSession.savedPageIndex(pdf, removed.id))
        assertNull(DocumentSession.savedPageIndex(pdf, PageId("inserted-unknown")))
        assertEquals(0, DocumentSession.savedPageIndex(pdf, first.id))
    }

    @Test
    fun `page IDs find their Chapter even after its first page is removed`() {
        val session = notebook()
        val start = session.addChapter()
        val inserted = checkNotNull(session.addNotebookPage(listOf(start.id)))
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
    fun `the only Chapter's name lasts, and undoing it leaves the Chapters out of the Ink file again`() {
        val session = notebook()
        assertTrue(session.renameChapter(first.id, "Circuits"))
        session.saveNow()
        val renamed = open()
        assertEquals(listOf(Chapter("Circuits", first.id)), renamed.chapters)
        assertTrue(renamed.warnings.isEmpty())
        assertFalse("opening is no undo step", renamed.canUndo)

        assertTrue(session.undo())
        assertFalse(session.canUndo)
        session.saveNow()
        assertEquals(emptyList<Chapter>(), savedFile().chapters)
    }

    @Test
    fun `the first Chapter's new name lasts when the second one goes again`() {
        val session = notebook()
        assertTrue(session.renameChapter(first.id, "Circuits"))
        val second = session.addChapter()
        assertTrue(session.renameChapter(second.id, "Mesh"))
        session.saveNow()
        assertEquals(listOf("Circuits", "Mesh"), open().chapters.map { it.name })

        // The only page of a Chapter can't be removed, so undoing the split is what takes it away.
        assertFalse(session.removePage(second.id))
        repeat(2) { assertTrue(session.undo()) }
        session.saveNow()
        val reopened = open()
        assertEquals(listOf(Chapter("Circuits", first.id)), reopened.chapters)
        assertEquals(listOf(first), reopened.pages)
    }

    @Test
    fun `opening a Notebook with no Chapters stored leaves its Ink file as it was, and ink adds none`() {
        val session = notebook()
        val before = Files.readString(inkFile)
        assertEquals("Chapter 1", session.chapters.single().name)
        session.saveNow()
        assertEquals(before, Files.readString(inkFile))
        session.addStroke(stroke("new", first.id))
        session.saveNow()
        assertEquals(emptyList<Chapter>(), savedFile().chapters)
    }

    @Test
    fun `renaming trims spaces and refuses a blank name or an unknown Chapter without an undo step`() {
        val session = notebook()
        assertFalse(session.renameChapter(first.id, "  "))
        assertFalse(session.renameChapter(PageId("inserted-unknown"), "Circuits"))
        assertFalse(session.canUndo)
        assertTrue(session.renameChapter(first.id, "  Ch 1 Thevenin "))
        assertEquals("Ch 1 Thevenin", session.chapters.single().name)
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
        val next = checkNotNull(session.insertPageAfter(start.id, PageBackground.GRID))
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
    fun `Add page ends the chosen Chapter and Insert page after stays inside it`() {
        val session = notebook()
        val second = session.addChapter()
        val extra = checkNotNull(session.addNotebookPage(listOf(first.id)))
        assertEquals(listOf(first, extra, second), session.pages)
        assertTrue(session.undo())
        assertEquals(listOf(first, second), session.pages)
        assertTrue(session.redo())
        val grid = checkNotNull(session.insertPageAfter(extra.id, PageBackground.GRID))
        val ordered = listOf(first, extra, grid, second)
        assertEquals(ordered, session.pages)
    }

    @Test
    fun `an Export runs c1 p1, c1 p2, c2 p1, c3 p1 whatever order the pages were added and written in`() {
        val session = notebook()
        val second = session.addChapter()
        val third = session.addChapter()
        val extra = checkNotNull(session.addNotebookPage(listOf(first.id)))
        val written = mapOf("c3 p1" to third, "c2 p1" to second, "c1 p2" to extra, "c1 p1" to first)
        written.forEach { (name, page) -> session.addStroke(stroke(name, page.id)) }

        fun exported(from: DocumentSession) =
            (ExportPlan.of(from.snapshot(), inkWanted = true) as ExportPlan.WithInk)
                .pages
                .map { page ->
                    page.strokes
                        .single()
                        .id.value
                }

        val order = listOf("c1 p1", "c1 p2", "c2 p1", "c3 p1")
        assertEquals(order, exported(session))
        session.saveNow()
        assertEquals(order, exported(open()))
    }

    @Test
    fun `an Ink file with bad Chapter boundaries opens as one Chapter with its ink editable`() {
        val page = InkPage(PageId("inserted-a"), PageBackground.LINED)
        val old = stroke("old", page.id)
        val chapters = listOf(Chapter("One", first.id), Chapter("Two", PageId("gone")))
        val session = notebook(original.copy(pages = listOf(first, page), strokes = listOf(old), chapters = chapters))

        assertTrue(session.warnings.single() is SessionWarning.ChaptersIgnored)
        assertFalse(session.readOnly)
        assertEquals(listOf(Chapter("Chapter 1", first.id)), session.chapters)
        val new = stroke("new", page.id)
        session.addStroke(new)
        session.saveNow()
        val reopened = open()
        assertEquals(listOf(old, new), reopened.strokes)
        assertTrue(reopened.warnings.isEmpty())
    }

    @Test
    fun `Keep the other warns when the kept copy's Chapters can't be used`() {
        val copy = pdf.resolveSibling("notes.pdf.ink.json.2026-12-22_10.00.00.foldersync.old")
        Files.writeString(copy, InkFileCodec.encode(original.copy(chapters = listOf(Chapter("One", PageId("gone"))))))
        val session = notebook()
        assertTrue(session.warnings.isEmpty())
        session.keepTheOther()
        assertTrue(session.warnings.single() is SessionWarning.ChaptersIgnored)
        assertFalse(session.readOnly)
    }

    @Test
    fun `Add page goes after the pages shown when the PDF lost the page a Chapter starts on`() {
        val last = InkPage(PageId("inserted-a"), PageBackground.LINED)
        val chapters = listOf(Chapter("One", first.id), Chapter("Two", PageId.ofPdfPage(1)))
        val session = notebook(original.copy(2, InkFile.pdfPages(2) + last, chapters = chapters))
        // The viewer can't draw page 2, so it shows the rest as one Chapter.
        val added = session.addNotebookPage(listOf(first.id, last.id))
        assertEquals(added, session.pages.last())
    }

    @Test
    fun `Add page and Insert page after take a page another Tab removed without throwing`() {
        val session = notebook()
        val start = session.addChapter()
        val next = checkNotNull(session.insertPageAfter(start.id, PageBackground.LINED))
        assertTrue(session.removePage(start.id))
        assertNull(session.insertPageAfter(start.id, PageBackground.LINED))
        assertNull(session.addNotebookPage(listOf(start.id)))
        assertEquals(listOf(first, next), session.pages)
        val added = session.addNotebookPage(listOf(start.id, next.id))
        assertEquals(listOf(first, next, added), session.pages)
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
