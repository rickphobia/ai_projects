package com.rickphobia.ricknotes.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.revisionlog.ThreeLevelCourses
import com.rickphobia.ricknotes.core.settings.CourseFoldersLoader
import com.rickphobia.ricknotes.core.settings.InvalidSettingException
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.core.studyfolder.CourseFolders
import com.rickphobia.ricknotes.home.CourseFolderActions
import com.rickphobia.ricknotes.logging.AppLog
import java.io.File

/** The Course folder marks as the screens see them: loaded once, saved on every change. */
class CourseFoldersSetting<S>(
    private val settings: S,
) : CourseFolderActions where S : SettingsSource, S : SettingsStore {
    // Set by [load], so it has to come before [folders].
    private var unusable = false

    override var folders by mutableStateOf(load())
        private set

    override fun mark(folder: String) = change(folders.mark(folder), "marked")

    override fun unmark(folder: String) = change(folders.unmark(folder), "unmarked")

    /** The marks on and inside the folder [from] follow it to [to], renamed or moved in the app. */
    fun renamed(
        from: String,
        to: String,
    ) {
        val renamed = folders.renamed(from, to)
        if (renamed != folders) change(renamed, "marks followed a rename")
    }

    /**
     * Keeps the Course folders of the old three-level default that hold a Revision log in
     * [studyFolder] ([ThreeLevelCourses]). Does it once, before any screen can add to a log, so on
     * the main thread; after that it only reads a setting.
     */
    fun keepOldCourses(studyFolder: File) {
        // Unusable stored marks are left for the next mark to rewrite, not overwritten from here.
        if (unusable || CourseFoldersLoader.oldCoursesKept(settings)) return
        val started = System.nanoTime()
        val kept =
            ThreeLevelCourses.keep(folders, studyFolder.toPath()) { folder, error ->
                AppLog.w("Old Course folders: left out ${folder.fileName}: ${error.javaClass.simpleName}")
            } ?: return
        CourseFoldersLoader.saveOldCourses(settings, kept)
        val added = kept.marked.size - folders.marked.size
        AppLog.i("Old Course folders: $added kept in ${(System.nanoTime() - started) / NANOS_PER_MS} ms")
        folders = kept
    }

    private fun change(
        folders: CourseFolders,
        what: String,
    ) {
        CourseFoldersLoader.save(settings, folders)
        unusable = false
        AppLog.i("Course folder $what (${folders.marked.size} marked, ${folders.unmarked.size} unmarked)")
        this.folders = folders
    }

    // Broken lists mustn't hide the tree: the default depth still works, and the next mark rewrites them.
    private fun load(): CourseFolders =
        try {
            CourseFoldersLoader.load(settings)
        } catch (e: InvalidSettingException) {
            AppLog.w("stored Course folder marks unusable, using the default: ${e.message}")
            unusable = true
            CourseFolders()
        }
}

private const val NANOS_PER_MS = 1_000_000
