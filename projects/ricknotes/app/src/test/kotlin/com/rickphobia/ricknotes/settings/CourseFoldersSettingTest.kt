package com.rickphobia.ricknotes.settings

import com.rickphobia.ricknotes.core.settings.CourseFoldersLoader.COURSE_MARKS_KEY
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CourseFoldersSettingTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val study by lazy { temp.newFolder("Study") }
    private val stored = MapSettings()

    /** The setting as the app makes it at every start, from the same stored settings. */
    private fun afterStart() = CourseFoldersSetting(stored).also { it.keepOldCourses(study) }

    private fun logIn(course: String) = assertTrue(File(study, "$course/_revision_log").mkdirs())

    @Test
    fun `an update keeps the marked courses and the old three-level ones that hold a log`() {
        stored.write(COURSE_MARKS_KEY, "y1s1/circuit")
        logIn("y1s1/circuit")
        logIn("y1s1/circuit/tutorials")

        val folders = afterStart().folders

        assertEquals("y1s1/circuit", folders.courseFolderOfDocument("y1s1/circuit/lec1.pdf"))
        assertEquals("y1s1/circuit/tutorials", folders.courseFolderOfDocument("y1s1/circuit/tutorials/t1.pdf"))
    }

    @Test
    fun `an old course unmarked after the update stays unmarked at the next start`() {
        logIn("y1s1/circuit/tutorials")
        afterStart().unmark("y1s1/circuit/tutorials")

        assertFalse(afterStart().folders.isCourse("y1s1/circuit/tutorials"))
    }

    @Test
    fun `a Study folder that can't be listed is tried again at the next start`() {
        logIn("y1s1/circuit/tutorials")
        CourseFoldersSetting(stored).keepOldCourses(File(study, "gone"))

        assertTrue(afterStart().folders.isCourse("y1s1/circuit/tutorials"))
    }

    @Test
    fun `stored marks that can't be read are not overwritten`() {
        stored.write(COURSE_MARKS_KEY, "/broken")
        logIn("y1s1/circuit/tutorials")

        afterStart()

        assertEquals("/broken", stored.read(COURSE_MARKS_KEY))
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
