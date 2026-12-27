package com.rickphobia.ricknotes.core.studyfolder

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.inkfile.InkFileCodec
import com.rickphobia.ricknotes.core.session.InkFileStore
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        wanted: String? = null,
    ) = StudyNotebooks(study.toPath(), maker, used).of(course, courses, before, wanted)

    private fun find(
        course: String = CIRCUIT,
        before: List<String> = emptyList(),
        wanted: String? = null,
        folderCourses: CourseFolders = courses,
    ) = StudyNotebooks(study.toPath(), maker, used).find(course, folderCourses, before, wanted)

    private fun list(
        paths: List<String>,
        course: String = CIRCUIT,
        folderCourses: CourseFolders = courses,
    ) = StudyNotebooks(study.toPath(), maker, used).list(course, folderCourses, paths)

    private fun lecturePdf(path: String): String {
        File(study, path).apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1))
        }
        return path
    }

    private fun inkFile(
        pdfPath: String,
        ink: InkFile,
    ) {
        val file = InkFileStore(study.toPath().resolve(pdfPath)).inkFile
        Files.write(file, InkFileCodec.encode(ink).toByteArray(Charsets.UTF_8))
    }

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

    @Test
    fun `wanted wins over the last used, also when not in used`() {
        folder(CIRCUIT)
        val first = of()
        val inUsed = notebook("Used.pdf")
        used.opened(inUsed)
        val notInUsed = notebook("Fresh.pdf")

        assertEquals(first, of(wanted = first))
        assertEquals(listOf(first, inUsed), used.paths())
        assertEquals(notInUsed, of(wanted = notInUsed))
        assertEquals(listOf(notInUsed, first, inUsed), used.paths())
    }

    @Test
    fun `a lecture PDF, another course, a missing file and a nested course do not win`() {
        folder(CIRCUIT)
        folder("y1s1/calc")
        val last = of()
        val lecture = lecturePdf("$CIRCUIT/lec1.pdf")
        inkFile(lecture, InkFile(1, InkFile.pdfPages(1), emptyList(), notebook = null))
        val otherCourse = maker.create("y1s1/calc", courses, PageBackground.LINED, "Other.pdf")
        val nestedCourses = courses.mark("$CIRCUIT/sub")
        folder("$CIRCUIT/sub")
        val nested = maker.create("$CIRCUIT/sub", nestedCourses, PageBackground.LINED, "Sub.pdf")

        assertEquals(last, find(wanted = lecture))
        assertEquals(last, find(wanted = otherCourse))
        assertEquals(last, find(wanted = "$CIRCUIT/missing.pdf"))
        assertEquals(last, find(wanted = nested, folderCourses = nestedCourses))
        assertEquals(
            last,
            StudyNotebooks(study.toPath(), maker, used).of(CIRCUIT, nestedCourses, wanted = nested),
        )
    }

    @Test
    fun `find creates and notes nothing and agrees with of`() {
        folder(CIRCUIT)
        assertNull(find())
        assertEquals(0, pdfs(CIRCUIT))
        assertEquals(emptyList<String>(), used.paths())

        val made = of()
        assertEquals(made, find())
        val other = notebook("Other.pdf")
        assertEquals(other, find(wanted = other))
        assertEquals(listOf(made), used.paths())
        assertEquals(other, of(wanted = other))
        assertEquals(listOf(other, made), used.paths())
    }

    @Test
    fun `list puts used first in order, then other Notebooks by path, skipping lectures and damaged ink`() {
        folder(CIRCUIT)
        folder("$CIRCUIT/w1")
        folder("y1s1/calc")
        val zeta = notebook("Zeta.pdf")
        val alpha = notebook("Alpha.pdf")
        val usedFirst = notebook("UsedFirst.pdf")
        val usedSecond = notebook("UsedSecond.pdf")
        val usedNotListed = notebook("NotListed.pdf")
        val sub = maker.create("$CIRCUIT/w1", courses, PageBackground.LINED, "Notes.pdf")
        used.opened(usedSecond)
        used.opened(usedFirst)
        used.opened(usedNotListed)

        val lectureWithInk = lecturePdf("$CIRCUIT/lec1.pdf")
        inkFile(lectureWithInk, InkFile(1, InkFile.pdfPages(1), emptyList(), notebook = null))
        val lectureWithWord = lecturePdf("$CIRCUIT/lec2.pdf")
        val lec2Ink = InkFileStore(study.toPath().resolve(lectureWithWord)).inkFile
        val nullNotebookJson =
            """{"formatVersion":1,"pdfPageCount":1,"pages":[{"id":"pdf-1"}],"strokes":[],"notebook":null}"""
        Files.write(lec2Ink, nullNotebookJson.toByteArray())
        val damaged = lecturePdf("$CIRCUIT/damaged.pdf")
        val damagedInk = InkFileStore(study.toPath().resolve(damaged)).inkFile
        Files.write(damagedInk, """{"notebook":"lined","broken":""".toByteArray())
        val dirAsInk = lecturePdf("$CIRCUIT/dirink.pdf")
        InkFileStore(study.toPath().resolve(dirAsInk)).inkFile.toFile().mkdirs()
        val otherCourse = maker.create("y1s1/calc", courses, PageBackground.LINED, "Calc.pdf")
        val nestedCourses = courses.mark("$CIRCUIT/sub")
        folder("$CIRCUIT/sub")
        val nested = maker.create("$CIRCUIT/sub", nestedCourses, PageBackground.LINED, "Nested.pdf")

        val all =
            listOf(
                zeta,
                alpha,
                usedFirst,
                usedSecond,
                sub,
                lectureWithInk,
                lectureWithWord,
                damaged,
                dirAsInk,
                otherCourse,
                nested,
            )
        assertEquals(
            listOf(usedFirst, usedSecond, alpha, zeta, sub),
            list(all, folderCourses = nestedCourses),
        )
    }

    private companion object {
        const val CIRCUIT = "y1s1/circuit"
    }
}
