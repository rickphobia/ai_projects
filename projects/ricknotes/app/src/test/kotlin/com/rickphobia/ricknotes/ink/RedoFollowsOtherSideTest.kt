package com.rickphobia.ricknotes.ink

import androidx.compose.runtime.derivedStateOf
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.PictureSpot
import com.rickphobia.ricknotes.core.session.InkClip
import com.rickphobia.ricknotes.core.session.InkLanding
import com.rickphobia.ricknotes.core.session.PageOffset
import com.rickphobia.ricknotes.core.session.PasteSpot
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch

class RedoFollowsOtherSideTest {
    @get:Rule val temp = TemporaryFolder()
    private val page = PageId.ofPdfPage(0)
    private val tabs = mutableListOf<DocumentInk>()
    private val a by lazy { open("A") }
    private val b by lazy { open("B") }

    private fun open(name: String) = DocumentInk.open(temp.newFile("$name.pdf"), 1).also { tabs.add(it) }

    @After
    fun close() = tabs.forEach { it.close() }

    private fun place() =
        runBlocking {
            val image = temp.newFile("pic.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            a.place(image, "png", PictureSpot(page, PictureFrame(10f, 10f, 30f, 30f)))
        }

    private fun cut(
        from: DocumentInk,
        to: DocumentInk,
    ) {
        from.catchUp()
        val picture = from.picturesOn(page).single()
        val clip = checkNotNull(InkClip.cut(from.side, emptySet(), setOf(picture.id)) { from.side })
        val spot = PasteSpot(page, PagePoint(150f, 150f), 595f, 842f)
        checkNotNull(clip.pasteOn(to.side, spot, clip.bringImages(to.side)))
    }

    @Test
    fun `undoing the earlier move on A greys Redo on B`() {
        val picture = place()
        assertTrue(a.side.move(emptySet(), setOf(picture.id), InkLanding(page, null, PageOffset(5f, 5f))))
        cut(a, b)
        assertTrue(a.undo())
        val redo = derivedStateOf { b.canRedo }
        assertTrue(redo.value)
        assertTrue(a.undo())
        assertFalse(redo.value)
    }

    @Test
    fun `redoing the first cut on A enables Redo on C`() {
        val c = open("C")
        place()
        cut(a, b)
        cut(b, c)
        assertTrue(a.undo())
        val redo = derivedStateOf { c.canRedo }
        assertFalse(redo.value)
        a.redo()
        assertTrue(redo.value)
    }

    @Test
    fun `closing A greys Redo on B without changing ink`() {
        place()
        cut(a, b)
        assertTrue(a.undo())
        val redo = derivedStateOf { b.canRedo }
        assertTrue(redo.value)
        val revision = a.revision
        tabs.remove(a)
        a.close()
        assertFalse(redo.value)
        assertEquals(revision, a.revision)
    }

    @Test
    fun `reopening A before its save ends keeps the session, takes ink again and restores Redo on B`() {
        place()
        cut(a, b)
        assertTrue(a.undo())
        val redo = derivedStateOf { b.canRedo }
        assertTrue(redo.value)
        val revision = a.revision
        val aPdf = File(temp.root, "A.pdf")
        val saveStarted = CountDownLatch(1)
        val letSaveRun = CountDownLatch(1)
        SaveThread.run {
            saveStarted.countDown()
            letSaveRun.await()
        }
        try {
            saveStarted.await()
            tabs.remove(a)
            a.close()
            assertFalse(a.side.takesInk)
            assertFalse(redo.value)

            val reopened = DocumentInk.open(aPdf, 1).also { tabs.add(it) }
            assertSame(a.side, reopened.side)
            assertTrue(reopened.side.takesInk)
            assertTrue(redo.value)
            assertEquals(revision, reopened.revision)
            val picture = reopened.picturesOn(page).single()
            assertTrue(reopened.side.move(emptySet(), setOf(picture.id), InkLanding(page, null, PageOffset(5f, 5f))))
        } finally {
            letSaveRun.countDown()
        }
    }

    @Test
    fun `unrelated changes leave the cached value alone`() {
        var reads = 0
        val redo =
            derivedStateOf {
                reads++
                b.canRedo
            }
        assertFalse(redo.value)
        place()
        assertTrue(a.undo())
        assertFalse(redo.value)
        assertEquals(1, reads)
    }
}
