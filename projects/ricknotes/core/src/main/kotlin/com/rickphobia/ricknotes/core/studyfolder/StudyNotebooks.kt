package com.rickphobia.ricknotes.core.studyfolder

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.inkfile.InkFileCodec
import com.rickphobia.ricknotes.core.inkfile.InkFileDamaged
import com.rickphobia.ricknotes.core.session.InkFileStore
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/**
 * Which Notebook of a Course folder in the Study folder at [root] a revise session goes in: the one
 * last used with the AI panel on, as [used] lists them, or else "Study notes", made by [maker] if need be.
 */
class StudyNotebooks(
    private val root: Path,
    private val maker: Notebooks,
    private val used: RecentDocuments<*>,
) {
    /**
     * The tree path of the Notebook for [course], one of [courses]. Of [before], the Documents that had the
     * AI panel on before [used] was kept, the first Notebook counts too. Slow: call it off the main thread.
     *
     * @throws NotebookNotCreated if there is none and it can't be made.
     */
    fun of(
        course: String,
        courses: CourseFolders,
        before: List<String> = emptyList(),
    ): String {
        val inCourse = { path: String -> courses.courseFolderOfDocument(path) == course }
        val folder = Notebooks.notebookFolder(course, courses) { Files.isDirectory(root.resolve(it), NOFOLLOW) }
        val known =
            used.paths().firstOrNull { inCourse(it) && Files.isRegularFile(root.resolve(it), NOFOLLOW) }
                ?: (before.filter(inCourse) + childPath(folder, NAME)).firstOrNull(::isNotebook)
        return (known ?: maker.create(course, courses, PageBackground.LINED, NAME)).also(used::opened)
    }

    // A PDF that only has the name, such as a lecturer's own "Study notes", has no pages to add to.
    private fun isNotebook(path: String): Boolean {
        val pdf = root.resolve(path)
        val ink = InkFileStore(pdf).inkFile
        return try {
            Files.isRegularFile(pdf, NOFOLLOW) &&
                InkFileCodec.decode(Files.readAllBytes(ink).decodeToString(), "${ink.fileName}").notebook != null
        } catch (_: IOException) {
            false
        } catch (_: InkFileDamaged) {
            false
        }
    }

    companion object {
        const val NAME = "Study notes.pdf"
        private val NOFOLLOW = LinkOption.NOFOLLOW_LINKS

        /** The Notebooks used with the AI panel on, the last one first. More than anyone has courses. */
        fun <S> used(settings: S) where S : SettingsSource, S : SettingsStore =
            RecentDocuments(settings, key = "study_notebooks", limit = 50)
    }
}
