package com.rickphobia.ricknotes.core.studyfolder

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.file.Files

class StudyNotebooksTest {
    @get:Rule
    val temp = TemporaryFolder()

    private object Settings : SettingsSource, SettingsStore {
        val stored = mutableMapOf<String, String>()

        override fun read(key: String): String? = stored[key]

        override fun write(
            key: String,
            value: String,
        ) {
            stored[key] = value
        }
    }

    private val courses = CourseFolders()
    private val study by lazy { temp.newFolder("Study") }
    private val scratch by lazy { temp.newFolder("scratch").toPath() }
    private val maker by lazy { Notebooks(study.toPath(), scratch) { _, to -> Files.write(to, byteArrayOf(7)) } }
    private val used = StudyNotebooks.used(Settings)

    init {
        Settings.stored.clear()
    }

    private fun folder(path: String) = File(study, path).apply { mkdirs() }

    private fun of(
        course: String = CIRCUIT,
        before: List<String> = emptyList(),
    ) = StudyNotebooks(study.toPath(), maker, used).of(course, courses, before)

    private fun notebook(name: String) = maker.create(CIRCUIT, courses, PageBackground.GRID, name)

    private fun pdfs(folder: String) = File(study, folder).list().orEmpty().count { it.endsWith(".pdf") }

    @Test
    fun `the first Start makes Study notes and the second finds it`() {
        folder(CIRCUIT)
        assertEquals("$CIRCUIT/Study notes.pdf", of())
        assertEquals("$CIRCUIT/Study notes.pdf", of())
        assertEquals(1, pdfs(CIRCUIT))
    }

    @Test
    fun `it goes in pnotes, and each course has its own`() {
        folder("$CIRCUIT/pnotes")
        folder("y1s1/calc")
        assertEquals("$CIRCUIT/pnotes/Study notes.pdf", of())
        assertEquals("y1s1/calc/Study notes.pdf", of("y1s1/calc"))
        assertEquals("$CIRCUIT/pnotes/Study notes.pdf", of())
    }

    @Test
    fun `the Notebook last used with the AI panel comes first`() {
        folder(CIRCUIT)
        of()
        used.opened(notebook("Mine.pdf"))
        assertEquals("$CIRCUIT/Mine.pdf", of())
    }

    @Test
    fun `renamed in the app it is still the one, moved to another course it isn't`() {
        folder(CIRCUIT)
        folder("y1s1/calc")
        val made = of()
        File(study, made).renameTo(File(study, "$CIRCUIT/Circuits.pdf"))
        used.renamed(made, "$CIRCUIT/Circuits.pdf")
        assertEquals("$CIRCUIT/Circuits.pdf", of())
        File(study, "$CIRCUIT/Circuits.pdf").renameTo(File(study, "y1s1/calc/Circuits.pdf"))
        used.renamed("$CIRCUIT/Circuits.pdf", "y1s1/calc/Circuits.pdf")
        assertEquals("y1s1/calc/Circuits.pdf", of("y1s1/calc"))
        assertEquals("its ink stayed behind", "$CIRCUIT/Study notes (2).pdf", of())
    }

    @Test
    fun `deleted outside the app, its ink is not written over`() {
        folder(CIRCUIT)
        val made = File(study, of())
        val ink = File(study, "$CIRCUIT/Study notes.pdf.ink.json")
        val before = ink.readBytes() + ' '.code.toByte()
        ink.writeBytes(before)
        assertTrue(made.delete())
        assertEquals("$CIRCUIT/Study notes (2).pdf", of())
        assertArrayEquals(before, ink.readBytes())
        assertEquals("$CIRCUIT/Study notes (2).pdf", of())
    }

    // The receiver tells a course by the files in it, and passes over exactly these names.
    @Test
    fun `it is only ever named Study notes, or with a number behind it`() {
        folder(CIRCUIT)
        val names =
            List(11) {
                Settings.stored.clear()
                of().also { File(study, it).delete() }.substringAfterLast('/')
            }
        assertEquals(listOf("Study notes.pdf") + (2..11).map { "Study notes ($it).pdf" }, names)
    }

    @Test
    fun `a scratch pad left behind isn't taken over`() {
        folder("$CIRCUIT/Study notes.pdf.scratch")
        assertEquals("$CIRCUIT/Study notes (2).pdf", of())
    }

    @Test
    fun `on a tablet that forgot, a Study notes that is a Notebook is found and any other PDF isn't`() {
        folder(CIRCUIT)
        of()
        Settings.stored.clear()
        assertEquals("$CIRCUIT/Study notes.pdf", of())

        folder("y1s1/calc")
        val lecturers = File(study, "y1s1/calc/Study notes.pdf").apply { writeBytes(byteArrayOf(1)) }
        assertEquals("y1s1/calc/Study notes (2).pdf", of("y1s1/calc"))
        assertArrayEquals(byteArrayOf(1), lecturers.readBytes())
    }

    @Test
    fun `after an update, a Notebook that had the AI panel on is found`() {
        folder(CIRCUIT)
        File(study, "$CIRCUIT/lec1.pdf").writeBytes(byteArrayOf(1))
        val mine = notebook("Mine.pdf")
        assertEquals(mine, of(before = listOf("y1s1/calc/Other.pdf", "$CIRCUIT/lec1.pdf", mine)))
    }

    @Test
    fun `nothing is remembered when it can't be made`() {
        folder(CIRCUIT)
        val failing = Notebooks(study.toPath(), scratch) { _, _ -> throw IOException("disk full") }
        assertThrows(NotebookNotCreated::class.java) {
            StudyNotebooks(study.toPath(), failing, used).of(CIRCUIT, courses)
        }
        assertEquals(emptyList<String>(), used.paths())
    }

    private companion object {
        const val CIRCUIT = "y1s1/circuit"
    }
}
