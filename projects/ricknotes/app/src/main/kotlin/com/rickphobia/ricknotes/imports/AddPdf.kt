package com.rickphobia.ricknotes.imports

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.core.studyfolder.CourseFolders
import com.rickphobia.ricknotes.core.studyfolder.Notebooks
import com.rickphobia.ricknotes.core.studyfolder.TreeNode
import com.rickphobia.ricknotes.files.PdfEntry
import com.rickphobia.ricknotes.logging.AppLog
import java.io.File

/** Copies the PDF at a content URI into a folder as [PdfCopyIn] does: the last call runs either way. */
typealias PdfCopier = (uri: String, folder: File, opened: (File) -> Unit, done: () -> Unit) -> Unit

/**
 * The Add PDF button's steps after Android's file picker: the picked PDF is [waiting] for its
 * folder, then [copying], then [added]. The pick stays in the app settings until its copy ends, so
 * an app Android killed asks for the folder again instead of losing it. This object itself must
 * outlive a restart of the screen, so a copy still running isn't asked about, or made, twice.
 */
class AddPdf<S>(
    private val settings: S,
    private val copyIn: PdfCopier,
) where S : SettingsSource, S : SettingsStore {
    /** The content URI of the picked PDF whose folder isn't chosen yet, or null when there is none. */
    var waiting by mutableStateOf(settings.read(KEY)?.ifBlank { null })
        private set

    var copying by mutableStateOf(false)
        private set

    /** The copy to open now, until [opened] says it was. */
    var added by mutableStateOf<PdfEntry?>(null)
        private set

    /** Android's file picker closed with [uri], or null when it was cancelled. */
    fun picked(uri: String?) {
        if (uri == null) return
        AppLog.i("Add PDF: picked, asking for its folder")
        settings.write(KEY, uri)
        waiting = uri
    }

    /** The folder question was cancelled, or the pick can't be read any more: nothing is copied. */
    fun forget() {
        if (waiting == null) return
        AppLog.i("Add PDF: dropped the pick, nothing copied")
        settings.write(KEY, "")
        waiting = null
    }

    /** Copies the waiting PDF into the folder at tree path [folder] of [studyFolder]. */
    fun copyTo(
        studyFolder: String,
        folder: String,
    ) {
        val uri = waiting ?: return
        waiting = null
        copying = true
        copyIn(uri, File(studyFolder, folder), { added = PdfEntry(it.path, folder, it.name) }) {
            settings.write(KEY, "")
            copying = false
        }
    }

    fun opened() {
        added = null
    }

    companion object {
        const val KEY = "picked_pdf"

        /** Where the folder question starts: the Course folder of the newest of [recent], else the top. */
        fun startFolder(
            courses: CourseFolders,
            recent: List<TreeNode.Document>,
        ): String = Notebooks.suggestedFolder(courses, recent = recent).orEmpty()
    }
}
