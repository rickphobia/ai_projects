package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.session.ConflictNotResolved
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * What a Tab draws after Keep mine or Keep the other. The Ink file and each Conflict copy hold one Picture
 * named after them, as drawing a stroke needs Android.
 */
class ConflictChoiceTest {
    @get:Rule val folder = TemporaryFolder()

    private val pdf by lazy { folder.newFile("tuto3.pdf").apply { writeText("not read here") } }
    private lateinit var ink: DocumentInk

    private val versions get() =
        File(folder.root, ".versions")
            .walk()
            .filter { it.isFile }
            .map(::pictureIn)
            .toList()

    @Before
    fun openWithTwoCopies() {
        File(folder.root, INK_FILE).writeText(inkWith("mine"))
        File(folder.root, "$INK_FILE.2026-11-23_23.34.39.foldersync.old").writeText(inkWith("other"))
        File(folder.root, "$INK_FILE.2026-11-24_23.34.39.foldersync.old").writeText(inkWith("second"))
        ink = DocumentInk.open(pdf, 1)
    }

    @After
    fun close() = ink.close()

    @Test
    fun `Keep the other draws the kept ink, though the warning leaves the screen first`() =
        runBlocking {
            chooseAndLeave { keepTheOther() }

            assertEquals("drawn", listOf("other"), drawn(ink))
            assertEquals("on disk", "other", pictureIn(File(folder.root, INK_FILE)))
            assertTrue("in Versions: $versions", "mine" in versions)
        }

    @Test
    fun `Keep mine tells every Tab, though the warning leaves the screen first`() =
        runBlocking {
            val before = ink.revision

            chooseAndLeave { keepMine() }

            assertTrue("the Tabs were told", ink.revision > before)
            assertEquals("drawn", listOf("mine"), drawn(ink))
            assertEquals("on disk", "mine", pictureIn(File(folder.root, INK_FILE)))
            assertTrue("in Versions: $versions", "other" in versions)
        }

    @Test
    fun `another Tab of the Document draws the kept ink too`() =
        runBlocking {
            val otherTab = DocumentInk.open(pdf, 1)

            chooseAndLeave { keepTheOther() }
            otherTab.catchUp()

            assertEquals("drawn", listOf("other"), drawn(otherTab))
            otherTab.close()
        }

    @Test
    fun `a second choice while the first is being made does nothing, from another Tab too`() =
        runBlocking {
            val otherTab = DocumentInk.open(pdf, 1)
            val choices =
                whileFilesWait {
                    val first = launch(start = CoroutineStart.UNDISPATCHED) { ink.keepMine() }
                    assertTrue("busy", otherTab.resolving)
                    val second = launch(start = CoroutineStart.UNDISPATCHED) { otherTab.keepTheOther() }
                    assertTrue("the second choice did nothing", second.isCompleted)
                    listOf(first, second)
                }
            choices.joinAll()

            assertFalse("busy after it", otherTab.resolving)
            assertEquals("still asked about", "$INK_FILE.2026-11-24_23.34.39.foldersync.old", ink.conflictCopy)
            assertEquals("drawn", listOf("mine"), drawn(ink))
            otherTab.close()
        }

    @Test
    fun `two Conflict copies are chosen about one after the other`() =
        runBlocking {
            chooseAndLeave { keepMine() }
            assertTrue("writing waits for the second", ink.readOnly)
            chooseAndLeave { keepTheOther() }

            assertFalse("read-only", ink.readOnly)
            assertEquals("drawn", listOf("second"), drawn(ink))
        }

    @Test
    fun `a copy that can't be read is told, changes nothing, and can be chosen about again`() =
        runBlocking {
            val copy = File(folder.root, checkNotNull(ink.conflictCopy)).apply { writeText("damaged") }

            val told = async { runCatching { ink.keepTheOther() }.exceptionOrNull() }.await()

            assertTrue("told: $told", told is ConflictNotResolved)
            assertFalse("the buttons stay grey", ink.resolving)
            assertEquals("still asked about", copy.name, ink.conflictCopy)
            assertEquals("drawn", listOf("mine"), drawn(ink))
            ink.keepMine()
            assertFalse("the copy is still there", copy.exists())
        }

    // This thread stands in for the main one. It is kept busy until the files are done, then the warning's
    // scope ends, as it does when the page is drawn again before the choice comes back to it.
    private suspend fun CoroutineScope.chooseAndLeave(choice: suspend DocumentInk.() -> Unit) {
        val asked = ink.conflictCopy
        val warning = launch(start = CoroutineStart.UNDISPATCHED) { ink.choice() }
        val giveUp = System.currentTimeMillis() + GIVE_UP_MS
        while (ink.conflictCopy == asked) {
            check(System.currentTimeMillis() < giveUp) { "the choice was never made" }
            Thread.sleep(1)
        }
        warning.cancel()
        warning.join()
    }

    // Every thread for file work is taken during [block], so no choice begun in it is done before its end.
    // Without this a choice is sometimes done at once, as its files take about a millisecond.
    private fun <T> CoroutineScope.whileFilesWait(block: () -> T): T {
        val taken = CountDownLatch(FILE_THREADS)
        val free = CountDownLatch(1)
        repeat(FILE_THREADS) {
            launch(Dispatchers.IO) {
                taken.countDown()
                free.await()
            }
        }
        try {
            check(taken.await(GIVE_UP_MS, TimeUnit.MILLISECONDS)) { "the threads for file work never came free" }
            return block()
        } finally {
            free.countDown()
        }
    }

    private fun drawn(ink: DocumentInk) = ink.picturesOn(PageId.ofPdfPage(0)).map { it.id.value }

    private fun pictureIn(file: File) = checkNotNull(PICTURE.find(file.readText())) { "no Picture" }.groupValues[1]

    private fun inkWith(picture: String) =
        """{"formatVersion":3,"pdfPageCount":1,"pages":[{"id":"pdf-1"}],"strokes":[],"pictures":[{"id":"$picture",""" +
            """"page":"pdf-1","image":"a.png","left":1,"top":1,"widthPt":9,"heightPt":9}]}"""

    private companion object {
        const val INK_FILE = "tuto3.pdf.ink.json"
        const val GIVE_UP_MS = 5_000L

        // As many as Dispatchers.IO has.
        val FILE_THREADS = maxOf(64, Runtime.getRuntime().availableProcessors())
        val PICTURE = Regex("\"pictures\":\\s*\\[\\s*\\{\\s*\"id\":\\s*\"(\\w+)\"")
    }
}
