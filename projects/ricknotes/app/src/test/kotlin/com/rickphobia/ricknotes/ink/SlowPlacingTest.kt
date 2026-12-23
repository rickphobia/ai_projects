package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.PictureSpot
import com.rickphobia.ricknotes.core.session.PictureNotPlaced
import com.rickphobia.ricknotes.viewer.reason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** A Picture whose image is still being copied when the last Tab of its Document closes. */
class SlowPlacingTest {
    @get:Rule val folder = TemporaryFolder()

    private val page = PageId.ofPdfPage(0)
    private val frame = PictureFrame(10f, 10f, 50f, 50f)
    private val newerImage by lazy { folder.newFile("newer.png").apply { writeBytes(byteArrayOf(4, 5)) } }
    private val pdf by lazy { folder.newFile("tuto3.pdf").apply { writeText("not read here") } }

    // A pipe: reading it waits until the test has written it, as a slow copy would.
    private val image by lazy {
        File(folder.root, "slow.png").also {
            assertEquals(0, ProcessBuilder("mkfifo", it.path).start().waitFor())
        }
    }

    @Test
    fun `a Document opened again meanwhile gets the Picture, and keeps what is added to it`() {
        closeWhilePlacing {
            DocumentInk.open(pdf, 1)
            checkNotNull(InkSessions.session(pdf)).run {
                // A second Picture, not a stroke: drawing one needs Android.
                placePicture(newerImage.toPath(), "png", page, frame)
                saveNow()
            }
        }
        // Longer than the save delay, so a session that had ended would have saved by now.
        Thread.sleep(AFTER_AUTOSAVE_MS)
        InkSessions.close(pdf)
        waitForSaves()

        val reopened = DocumentInk.open(pdf, 1)
        assertEquals("Conflict copy", null, reopened.conflictCopy)
        assertEquals("Pictures", 2, reopened.picturesOn(page).size)
        reopened.close()
    }

    @Test
    fun `the Document stays open until the Picture is saved, then closes`() {
        closeWhilePlacing { assertTrue("open while placing", InkSessions.isOpen(pdf)) }
        waitForSaves()

        assertFalse("open after placing", InkSessions.isOpen(pdf))
        val reopened = DocumentInk.open(pdf, 1)
        assertEquals("Pictures", 1, reopened.picturesOn(page).size)
        reopened.close()
    }

    @Test
    fun `a page removed meanwhile takes the Picture with it, and the Ink file still opens`() {
        val ink = DocumentInk.open(pdf, 1)
        val inserted = checkNotNull(ink.insertPageAfter(page, PageBackground.LINED))
        runBlocking {
            val spot = PictureSpot(inserted.id, frame)
            val placing = async(Dispatchers.Default) { runCatching { ink.place(image, "png", spot) } }
            image.outputStream().use { slow ->
                ink.removePage(inserted.id)
                slow.write(byteArrayOf(1, 2, 3))
            }
            val told = placing.await().exceptionOrNull() as PictureNotPlaced
            assertEquals("told", R.string.picture_drop_page_gone, told.reason)
        }
        ink.close()
        waitForSaves()

        val reopened = DocumentInk.open(pdf, 1)
        assertEquals("warnings", emptyList<Any>(), reopened.warnings)
        assertFalse("read-only", reopened.readOnly)
        reopened.close()
    }

    // Starts placing, closes the only Tab, runs [meanwhile], then lets the copy finish.
    private fun closeWhilePlacing(meanwhile: () -> Unit) =
        runBlocking {
            val ink = DocumentInk.open(pdf, 1)
            val placing = async(Dispatchers.Default) { ink.place(image, "png", PictureSpot(page, frame)) }
            // Opens once the copy has started reading.
            image.outputStream().use { slow ->
                ink.close()
                waitForSaves()
                meanwhile()
                slow.write(byteArrayOf(1, 2, 3))
            }
            placing.await()
        }

    private fun waitForSaves() {
        val done = CountDownLatch(1)
        SaveThread.run(done::countDown)
        assertTrue(done.await(5, TimeUnit.SECONDS))
    }

    private companion object {
        const val AFTER_AUTOSAVE_MS = 2_500L
    }
}
