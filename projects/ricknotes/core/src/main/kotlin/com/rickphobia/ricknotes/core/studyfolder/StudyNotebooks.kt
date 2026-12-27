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
     * The tree path of the Notebook for [course], one of [courses]. [wanted], when it is a Notebook of
     * [course], wins over the one last used. Of [before], the Documents that had the AI panel on before
     * [used] was kept, the first Notebook counts too. Slow: call it off the main thread.
     *
     * @throws NotebookNotCreated if there is none and it can't be made.
     */
    fun of(
        course: String,
        courses: CourseFolders,
        before: List<String> = emptyList(),
        wanted: String? = null,
    ): String =
        (find(course, courses, before, wanted) ?: maker.create(course, courses, PageBackground.LINED, NAME))
            .also(used::opened)

    /**
     * Same choice as [of], but read-only: returns null when [course] has no Notebook yet, and never makes a
     * file or writes [used]. Slow: call it off the main thread.
     */
    fun find(
        course: String,
        courses: CourseFolders,
        before: List<String> = emptyList(),
        wanted: String? = null,
    ): String? {
        val inCourse = { path: String -> courses.courseFolderOfDocument(path) == course }
        val knownUsed = used.paths().filter { inCourse(it) && isRegularFile(it) }
        val chosen = wanted?.takeIf { inCourse(it) && isRegularFile(it) && (it in knownUsed || isNotebook(it)) }
        return chosen
            ?: knownUsed.firstOrNull()
            ?: run {
                val folder = Notebooks.notebookFolder(course, courses) { Files.isDirectory(root.resolve(it), NOFOLLOW) }
                (before.filter(inCourse) + childPath(folder, NAME)).firstOrNull(::isNotebook)
            }
    }

    /**
     * The Notebooks of [course] among [paths]: those in [used] first in that order, then the rest by path.
     * Read-only: never makes a file or writes [used]. Slow: call it off the main thread.
     */
    fun list(
        course: String,
        courses: CourseFolders,
        paths: List<String>,
    ): List<String> {
        val inCourse = { path: String -> courses.courseFolderOfDocument(path) == course }
        val candidates = paths.filter { inCourse(it) && isRegularFile(it) }.distinct()
        val candidateSet = candidates.toSet()
        val first = used.paths().filter { it in candidateSet }.distinct()
        val firstSet = first.toSet()
        val rest = candidates.filterNot { it in firstSet }.filter(::isNotebook).sorted()
        return first + rest
    }

    private fun isRegularFile(path: String): Boolean = Files.isRegularFile(root.resolve(path), NOFOLLOW)

    // A PDF that only has the name, such as a lecturer's own "Study notes", has no pages to add to.
    private fun isNotebook(path: String): Boolean {
        val pdf = root.resolve(path)
        if (!Files.isRegularFile(pdf, NOFOLLOW)) return false
        val ink = InkFileStore(pdf).inkFile
        return Files.isRegularFile(ink, NOFOLLOW) &&
            try {
                val text = Files.readAllBytes(ink).decodeToString()
                // Many lecture PDFs have big Ink files without this field; skip a full decode there.
                text.contains("\"notebook\"") && InkFileCodec.decode(text, "${ink.fileName}").notebook != null
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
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
