package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.inkfile.Chapter
import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.inkfile.InkPage
import com.rickphobia.ricknotes.core.session.ChapterIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterPlacesTest {
    private val a4 = PageSize(595, 842)
    private val places = ChapterPlaces()

    private fun inserted(name: String) = InkPage(PageId("inserted-$name"), PageBackground.LINED)

    // Chapter 1 is pages 0 and 1, Chapter 2 is pages 2 and 3, Chapter 3 is page 4.
    private val inkPages = InkFile.pdfPages(1) + listOf("1b", "2a", "2b", "3a").map(::inserted)
    private val pages = documentPages(inkPages, listOf(a4))
    private val three = index(pages, "pdf-1", "inserted-2a", "inserted-3a")

    private fun index(
        pages: List<DocumentPage>,
        vararg starts: String,
    ) = ChapterIndex(pages.map { it.id }, starts.map { Chapter(it, PageId(it)) })

    private fun open(
        page: Int,
        zoom: Float = 1f,
        chapters: ChapterIndex = three,
    ) = places.reopen(ReadingPosition(page, zoom), pages, chapters)

    private fun show(target: Int? = null) = places.show(three, pages.size, target)

    @Test
    fun `the arrows show only with two or more Chapters and stop at each end`() {
        val one = index(pages, "pdf-1")
        open(page = 3, chapters = one)
        val whole = places.show(one, pages.size)
        assertFalse(whole.hasBar)
        assertEquals(0..4, whole.pages)

        open(page = 0)
        with(show()) { assertEquals(listOf(true, false, true), listOf(hasBar, hasPrevious, hasNext)) }
        places.select(1)
        with(show()) { assertEquals(listOf(true, true, true), listOf(hasBar, hasPrevious, hasNext)) }
        places.select(2)
        with(show()) { assertEquals(listOf(true, true, false), listOf(hasBar, hasPrevious, hasNext)) }
    }

    @Test
    fun `reopening shows the Chapter that holds the saved page, scrolled to it`() {
        open(page = 3, zoom = 2f)
        val shown = show()
        assertEquals(1, shown.index)
        assertEquals(2..3, shown.pages)
        assertEquals(1, shown.position.list.firstVisibleItemIndex)
        assertEquals(2f, shown.position.view.value.zoom)
    }

    @Test
    fun `the page reopened to is the one gone to until the pages move`() {
        open(page = 3)
        val position = show().position
        assertEquals(PageId("inserted-2b"), position.wentTo)
        position.moved()
        assertNull(position.wentTo)
    }

    @Test
    fun `each Chapter keeps the place it was left at`() {
        open(page = 1)
        val left = show().position
        places.select(1)
        assertNotSame(left, show().position)
        places.select(0)
        assertSame(left, show().position)
    }

    @Test
    fun `a newly visited Chapter starts at its first page and the current zoom`() {
        open(page = 1)
        show().position.view.value = ZoomView(3f, panX = 0f)
        val jumped = show(target = 1)
        assertEquals(0, jumped.position.list.firstVisibleItemIndex)
        assertEquals(3f, jumped.position.view.value.zoom)
    }

    @Test
    fun `the position saved in the tap is the page and zoom the Chapter then opens at`() {
        open(page = 3, zoom = 2f)
        show()
        assertEquals(ReadingPosition(4, 2f), places.positionOf(2, three))
        places.select(2)
        show().position.view.value = ZoomView(3f, panX = 0f)
        assertEquals(ReadingPosition(3, 2f), places.positionOf(1, three))
    }

    @Test
    fun `undo then redo of a new Chapter starts it at its first page and the current zoom`() {
        open(page = 3)
        places.select(2)
        val before = show().position
        before.view.value = ZoomView(4f, panX = 0f)
        places.select(1)
        show().position.view.value = ZoomView(2f, panX = 0f)
        places.select(2)
        show()

        val undone = places.show(index(pages.dropLast(1), "pdf-1", "inserted-2a"), pages.size - 1)
        assertEquals(1, undone.index)
        places.select(2)
        val redone = show()

        assertNotSame(before, redone.position)
        assertEquals(0, redone.position.list.firstVisibleItemIndex)
        assertEquals(2f, redone.position.view.value.zoom)
    }

    @Test
    fun `an undo and redo in the other Pane resets the Chapter of a hidden Tab too`() {
        open(page = 4, zoom = 3f)
        val before = show().position
        places.hide(ReadingPosition(0, 1f), pages)
        places.follow(pages.dropLast(1), index(pages.dropLast(1), "pdf-1", "inserted-2a"))
        places.follow(pages, three)
        open(page = 0)
        places.select(2)
        assertNotSame(before, show().position)
    }

    @Test
    fun `a hidden Tab stays on its page when the Ink file lists a page the PDF lost`() {
        // The viewer leaves the lost page out, so its index 2 is page b. The Ink file's index 2 is page a,
        // which the new page after it doesn't move.
        val listed = InkFile.pdfPages(2) + listOf(inserted("a"), inserted("b"))
        val before = documentPages(listed, listOf(a4))
        val chapters = index(before, "pdf-1")
        places.hide(ReadingPosition(2, 1.5f), before)
        assertNull(places.follow(before, chapters))

        val after = documentPages(listed.take(3) + inserted("new") + listed.drop(3), listOf(a4))
        assertEquals(ReadingPosition(3, 1.5f), places.follow(after, index(after, "pdf-1")))
        assertEquals("inserted-b", after[3].id.value)
        assertNull(places.follow(after, index(after, "pdf-1")))
    }

    @Test
    fun `returning to a hidden Tab keeps its scroll, and a place set by the other Pane replaces it`() {
        open(page = 3)
        val left = show().position
        places.hide(ReadingPosition(3, 1f), pages)
        open(page = 3)
        assertSame(left, show().position)
        open(page = 2, zoom = 2f)
        assertEquals(0, show().position.list.firstVisibleItemIndex)
        assertTrue(show().position !== left)
    }

    @Test
    fun `a saved page past the end opens the first page of the first Chapter`() {
        assertEquals(0, open(page = 5, zoom = 2f))
        val shown = show()
        assertEquals(0, shown.index)
        assertEquals(0, shown.position.list.firstVisibleItemIndex)
        assertEquals(2f, shown.position.view.value.zoom)
    }

    @Test
    fun `an empty page list opens an empty first Chapter`() {
        val none = index(emptyList())
        places.reopen(ReadingPosition(2, 1f), emptyList(), none)
        val shown = places.show(none, pageCount = 0)
        assertEquals(0, shown.index)
        assertTrue(shown.pages.isEmpty())
        assertEquals(0, shown.position.list.firstVisibleItemIndex)
    }

    @Test
    fun `a page jump counts within the Chapter shown, up to its last page`() {
        open(page = 2)
        val shown = pages.slice(show().pages)
        assertEquals("inserted-2b", pageFromNumber("2", shown)?.value)
        assertNull(pageFromNumber("3", shown))
        assertNull(pageFromNumber("0", shown))
        places.select(2)
        assertEquals("inserted-3a", pageFromNumber("1", pages.slice(show().pages))?.value)
    }

    @Test
    fun `a page partly above the screen keeps its place as it grows, and one below the top its distance`() {
        assertEquals(400, offsetAfterResize(above = 200, oldWidth = 1000, newWidth = 2000))
        assertEquals(100, offsetAfterResize(above = 200, oldWidth = 1000, newWidth = 500))
        assertEquals(-300, offsetAfterResize(above = -300, oldWidth = 1000, newWidth = 2000))
    }
}
