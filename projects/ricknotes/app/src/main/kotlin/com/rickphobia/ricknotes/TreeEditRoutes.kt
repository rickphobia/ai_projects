package com.rickphobia.ricknotes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.rickphobia.ricknotes.home.LocalNewNotebook
import com.rickphobia.ricknotes.home.TreeEditDialogs
import com.rickphobia.ricknotes.home.TreeEditHooks
import com.rickphobia.ricknotes.home.rememberTreeEditState
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.panes.pdfAt
import com.rickphobia.ricknotes.revisionlog.RevisionLogSessions
import com.rickphobia.ricknotes.settings.CourseFoldersSetting

/** What a tree edit in [studyFolder] needs beside the files. */
internal fun treeEditHooks(
    studyFolder: String,
    storage: AppStorage<*>,
    courseFolders: CourseFoldersSetting<*>,
) = TreeEditHooks(
    stillSaving = { file -> InkSessions.isOpen(file.toFile()) || RevisionLogSessions.isSaving(file) },
    followed = { from, to, documents ->
        storage.renamed(studyFolder, from, to, documents)
        courseFolders.renamed(from, to)
    },
    unnamedNotebook = storage.unnamedNotebook,
)

/**
 * Share the Notebook dialogs across Panes. Read focus on tap, after the Pane has taken the touch.
 * [content] gets the count of edits run, so an open tree drawer lists a new Notebook at once.
 */
@Composable
internal fun DocumentNotebooks(
    folder: String,
    storage: AppStorage<*>,
    courses: CourseFoldersSetting<*>,
    content: @Composable (editsRun: () -> Int) -> Unit,
) {
    val hooks = treeEditHooks(folder, storage, courses)
    val editing =
        rememberTreeEditState(folder, hooks, { courses.folders }) {
            storage.open(pdfAt(folder, it.path))
        }
    val newNotebook = { editing.newNotebookBeside(storage.layout.layout) }
    CompositionLocalProvider(LocalNewNotebook provides newNotebook) { content { editing.generation } }
    TreeEditDialogs(editing)
}
