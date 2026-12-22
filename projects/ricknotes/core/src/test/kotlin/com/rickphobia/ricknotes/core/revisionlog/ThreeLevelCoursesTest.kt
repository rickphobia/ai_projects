package com.rickphobia.ricknotes.core.revisionlog

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.session.FakeClock
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.studyfolder.CourseFolders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import java.time.ZoneOffset

class ThreeLevelCoursesTest {
    @get:Rule val folder = TemporaryFolder()

    private val studyFolder: Path by lazy { folder.root.toPath() }

    private fun logIn(course: String) {
        val at = Files.createDirectories(studyFolder.resolve(course))
        val session = RevisionLogSession.open(at, FakeClock(), ZoneOffset.UTC)
        val source = EntrySource("$course/t1.pdf", PageId("pdf-1"), 1, PageRect(0f, 0f, 10f, 10f))
        session.addEntry(EntryKind.MISTAKE, source, Snips(byteArrayOf(1), byteArrayOf(2)))
        session.saveNow()
    }

    private fun kept(folders: CourseFolders = CourseFolders()) =
        ThreeLevelCourses.keep(folders, studyFolder) { _, error -> throw error }

    @Test
    fun `a three-level folder with a Revision log stays the course of its Documents`() {
        logIn("Y1/Sem1/EE2001")
        logIn("y1s1/circuit/tutorials")
        Files.createDirectories(studyFolder.resolve("y1s1/circuit/notes"))

        val kept = kept()!!

        assertEquals("Y1/Sem1/EE2001", kept.courseFolderOfDocument("Y1/Sem1/EE2001/notes/lec3.pdf"))
        assertEquals("y1s1/circuit/tutorials", kept.courseFolderOfDocument("y1s1/circuit/tutorials/t1.pdf"))
        assertEquals("y1s1/circuit", kept.courseFolderOfDocument("y1s1/circuit/notes/lec3.pdf"))
    }

    @Test
    fun `marks made by hand stay, with no mark added for the logs they already cover`() {
        logIn("y1s1/circuit")
        logIn("Calc")
        val before = CourseFolders(marked = setOf("y1s1/circuit", "Calc"))

        assertEquals(before, kept(before))
    }

    @Test
    fun `a three-level folder unmarked by hand, or a deeper log, is left as it was`() {
        logIn("Y1/Sem1/EE2001")
        logIn("Y1/Sem1/EE2002/lab")
        val before = CourseFolders(unmarked = setOf("Y1/Sem1/EE2001"))

        assertEquals(before, kept(before))
    }

    @Test
    fun `a Study folder that can't be listed keeps nothing yet, so it is tried again`() {
        assertNull(ThreeLevelCourses.keep(CourseFolders(), studyFolder.resolve("gone")) { _, _ -> })
    }
}
