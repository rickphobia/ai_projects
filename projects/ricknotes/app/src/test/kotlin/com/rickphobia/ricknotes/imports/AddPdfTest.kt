package com.rickphobia.ricknotes.imports

import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.core.studyfolder.CourseFolders
import com.rickphobia.ricknotes.core.studyfolder.TreeNode
import com.rickphobia.ricknotes.core.studyfolder.copyPdfInto
import com.rickphobia.ricknotes.files.PdfEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AddPdfTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val study by lazy { temp.newFolder("Study").also { File(it, COURSE).mkdirs() } }
    private val download by lazy { temp.newFile("tuto3.pdf").apply { writeText("%PDF-1.7") } }
    private val settings = MapSettings()

    // The copy ends when the test says so, as a slow one from Drive would.
    private val running = mutableListOf<() -> Unit>()

    /** The state as a new process makes it, from the same settings. */
    private fun newState() =
        AddPdf(settings) { uri, folder, opened, done ->
            running += {
                val source = File(uri)
                if (source.isFile) opened(copyPdfInto(folder.toPath(), source.toPath(), source.name).path.toFile())
                done()
            }
        }

    private fun AddPdf<*>.pickAndCopy() {
        picked(download.path)
        copyTo(study.path, COURSE)
        endCopies()
    }

    private fun endCopies() {
        running.forEach { it() }
        running.clear()
    }

    private fun inCourse() = File(study, COURSE).list().orEmpty().sorted()

    @Test
    fun `the folder question starts on the Course folder of the newest Recent Document`() {
        val recent = listOf(document("y1s1/circuit/week1/tuto.pdf"), document("y1s2/maths/sets.pdf"))

        assertEquals("y1s1/circuit", AddPdf.startFolder(CourseFolders(), recent))
    }

    @Test
    fun `it starts at the top with no Recent Document, or a newest one in no course`() {
        assertEquals("", AddPdf.startFolder(CourseFolders(), emptyList()))
        assertEquals("", AddPdf.startFolder(CourseFolders(), listOf(document("loose.pdf"), document("a/b/c.pdf"))))
    }

    @Test
    fun `a picked PDF is copied into the chosen folder and opened once`() {
        val state = newState()

        state.pickAndCopy()

        assertEquals(PdfEntry(File(study, "$COURSE/tuto3.pdf").path, COURSE, "tuto3.pdf"), state.added)
        state.opened()
        assertNull(state.added)
        assertEquals(listOf("tuto3.pdf"), inCourse())
    }

    @Test
    fun `adding it again makes a second copy`() {
        newState().pickAndCopy()
        newState().pickAndCopy()

        assertEquals(listOf("tuto3 (2).pdf", "tuto3.pdf"), inCourse())
    }

    @Test
    fun `cancelling the file picker asks and copies nothing`() {
        val state = newState()

        state.picked(null)
        state.copyTo(study.path, COURSE)

        assertNull(state.waiting)
        assertTrue(running.isEmpty())
    }

    @Test
    fun `cancelling the folder question copies nothing and isn't asked again after a restart`() {
        val state = newState()
        state.picked(download.path)

        state.forget()
        state.copyTo(study.path, COURSE)

        assertTrue(running.isEmpty())
        assertNull(newState().waiting)
    }

    @Test
    fun `a pick whose folder wasn't chosen is asked about again after a restart`() {
        newState().picked(download.path)

        assertEquals(download.path, newState().waiting)
    }

    @Test
    fun `while a copy runs nothing is asked and a second tap copies nothing more`() {
        val state = newState()
        state.picked(download.path)
        state.copyTo(study.path, COURSE)

        state.copyTo(study.path, COURSE)

        assertTrue(state.copying)
        assertNull(state.waiting)
        assertEquals(1, running.size)
    }

    @Test
    fun `a pick is asked about again only if the app was killed before its copy ended`() {
        val state = newState()
        state.picked(download.path)
        state.copyTo(study.path, COURSE)

        assertEquals(download.path, newState().waiting)
        endCopies()
        assertNull(newState().waiting)
    }

    @Test
    fun `a PDF that can't be copied opens nothing and isn't asked about again`() {
        val state = newState()
        state.picked(File(temp.root, "gone.pdf").path)
        state.copyTo(study.path, COURSE)
        endCopies()

        assertNull(state.added)
        assertFalse(state.copying)
        assertNull(newState().waiting)
        assertTrue(inCourse().isEmpty())
    }

    private fun document(path: String) = TreeNode.Document(path.substringAfterLast('/'), path)

    private class MapSettings :
        SettingsSource,
        SettingsStore {
        private val stored = mutableMapOf<String, String>()

        override fun read(key: String): String? = stored[key]

        override fun write(
            key: String,
            value: String,
        ) {
            stored[key] = value
        }
    }

    private companion object {
        const val COURSE = "y1s1/circuit"
    }
}
