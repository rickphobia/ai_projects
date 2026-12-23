package com.rickphobia.ricknotes

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.inkfile.Chapter
import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.inkfile.InkFileCodec
import com.rickphobia.ricknotes.core.inkfile.InkPage
import com.rickphobia.ricknotes.core.layout.TabPosition
import com.rickphobia.ricknotes.core.revisionlog.EntrySource
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.panes.pdfAt
import com.rickphobia.ricknotes.viewer.ReadingPosition
import com.rickphobia.ricknotes.viewer.ReadingPositions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EntryOpenerTest {
    @get:Rule val temp = TemporaryFolder()

    private val study by lazy { temp.newFolder("usm").path }
    private val route by lazy { Screen.RevisionLog(study, "y1s1/circuit") }
    private val pdf by lazy {
        pdfAt(study, "y1s1/circuit/notes.pdf").also { File(it.path).run { checkNotNull(parentFile).mkdirs() } }
    }
    private val inkFile by lazy { File("${pdf.path}.ink.json") }
    private val storage by lazy { AppStorage(MapSettings(), NoPositions, temp.newFolder("received")) }
    private val went = mutableListOf<Screen>()
    private val logged = mutableListOf<Throwable?>()

    // Chapter 3 starts at index 3. The Entry was made on its second page when that was page 4.
    private val third = InkPage(PageId("inserted-3b"), PageBackground.LINED)
    private val source = EntrySource("y1s1/circuit/notes.pdf", third.id, 4, PageRect(0f, 0f, 1f, 1f))

    private fun saveNotebook() {
        val pages = listOf("1b", "2a", "3a").map { InkPage(PageId("inserted-$it"), PageBackground.LINED) }
        val all = InkFile.pdfPages(1) + pages + third
        val chapters = listOf(0, 2, 3).map { Chapter("Chapter $it", all[it].id) }
        val ink = InkFile.empty(1).copy(pages = all, notebook = PageBackground.LINED, chapters = chapters)
        inkFile.writeText(InkFileCodec.encode(ink))
    }

    /** Taps Open in Document [taps] times before the first has finished, then waits for it. */
    private fun tap(
        taps: Int = 1,
        read: ((File, PageId) -> Int?)? = null,
    ) = runBlocking {
        val log = { _: String, error: Throwable? -> logged += error }
        val opener =
            if (read == null) {
                EntryOpener(storage, route, this, { went += it }, log = log)
            } else {
                EntryOpener(storage, route, this, { went += it }, read, log)
            }
        repeat(taps) { opener.open(pdf, source) }
    }

    private fun assertOpenAt(page: Int) {
        val tab = checkNotNull(storage.layout.layout.selectedTab)
        assertEquals(pdf.treePath to page, tab.path to tab.position.pageIndex)
        assertEquals(listOf(Screen.Document(study, backTo = route)), went)
    }

    @Test
    fun `an Entry opens at its page by ID, wherever the page is now`() {
        saveNotebook()
        tap()
        assertOpenAt(page = 4)
        assertTrue(logged.isEmpty())
    }

    @Test
    fun `an Ink file cut off mid-sync opens at the recorded page and logs why`() {
        saveNotebook()
        inkFile.writeText(inkFile.readText().dropLast(40))
        tap()
        assertOpenAt(page = 3)
        assertEquals(1, logged.size)
    }

    @Test
    fun `any other read error opens at the recorded page and logs why`() {
        val denied = SecurityException("no access")
        tap { _, _ -> throw denied }
        assertOpenAt(page = 3)
        assertEquals(listOf<Throwable?>(denied), logged)
    }

    @Test
    fun `a double tap opens it once`() {
        saveNotebook()
        tap(taps = 2)
        assertOpenAt(page = 4)
    }

    @Test
    fun `an already open Tab moves to the Entry's page and is not opened again`() {
        saveNotebook()
        storage.layout.change {
            open(pdf.treePath, TabPosition(0, 1f)).open("y1s1/circuit/lec1.pdf", TabPosition(0, 1f))
        }
        tap()
        assertOpenAt(page = 4)
        assertEquals(
            2,
            storage.layout.layout.panes
                .single()
                .tabs.size,
        )
    }

    private object NoPositions : ReadingPositions {
        override fun load(documentPath: String): ReadingPosition? = null

        override fun save(
            documentPath: String,
            position: ReadingPosition,
        ) = Unit

        override fun delete(documentPath: String) = Unit
    }

    private class MapSettings :
        SettingsSource,
        SettingsStore {
        private val values = mutableMapOf<String, String>()

        override fun read(key: String): String? = values[key]

        override fun write(
            key: String,
            value: String,
        ) {
            values[key] = value
        }
    }
}
