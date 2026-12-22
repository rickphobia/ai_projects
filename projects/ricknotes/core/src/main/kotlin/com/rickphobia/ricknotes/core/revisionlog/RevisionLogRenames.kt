package com.rickphobia.ricknotes.core.revisionlog

import com.rickphobia.ricknotes.core.session.SaveStatus
import com.rickphobia.ricknotes.core.session.SharedSessions
import com.rickphobia.ricknotes.core.studyfolder.renamedPath
import java.io.IOException
import java.io.UncheckedIOException
import java.nio.file.Files
import java.nio.file.Path

/** Told about each Revision log a rename couldn't carry: its Entries keep their old paths, and the rename stands. */
typealias RenameNotCarriedListener = (courseFolder: Path, error: Exception) -> Unit

/** Carries the Entries of a renamed or moved Document or folder to its new path (decision 0007). */
object RevisionLogRenames {
    /**
     * The Document or folder at tree path [from] in [studyFolder] was renamed or moved to [to], on
     * disk already: every Revision log that names it has its Entries' paths changed, through
     * [using], which runs its block with the Course folder's session (the app's shared one, so a
     * log open on a screen takes the change itself instead of saving its old paths back). That is
     * any log in the Study folder, since an Entry stays in the log it was added to wherever its
     * Document moves. A log that can't be read or searched, or one naming [from] that holds fields
     * this app doesn't know, is told to [onNotCarried] and left as it is. Returns how many Entries
     * changed. Walks the Study folder: call it off the main thread.
     */
    fun follow(
        studyFolder: Path,
        from: String,
        to: String,
        using: (courseFolder: Path, use: (RevisionLogSession) -> Unit) -> Unit,
        onNotCarried: RenameNotCarriedListener,
    ): Int {
        var carried = 0
        for (courseFolder in ReviewQueue.courseFoldersWithLogs(studyFolder, onUnsearchable = onNotCarried)) {
            try {
                using(courseFolder) { session ->
                    val notCarried = whyNotCarried(courseFolder, session, from)
                    if (notCarried != null) {
                        onNotCarried(courseFolder, notCarried)
                    } else {
                        carried += session.renamed(from, to)
                    }
                }
            } catch (e: IOException) {
                onNotCarried(courseFolder, e)
            } catch (e: UncheckedIOException) {
                onNotCarried(courseFolder, e)
            }
        }
        return carried
    }

    // Rewriting a log that can't be read would empty it, and one with fields this app doesn't know
    // would drop them: only a log the app reads whole is rewritten. Only a log naming [from] is
    // checked, so the file is read again just for the logs a rename changes.
    private fun whyNotCarried(
        courseFolder: Path,
        session: RevisionLogSession,
        from: String,
    ): Exception? =
        session.damaged
            ?: RevisionLogUnknownFields(RevisionLogSession.LOG_FILE).takeIf {
                names(session, from) && holdsUnknownFields(courseFolder)
            }

    // Reads the log file again; a log not written yet holds nothing unknown.
    private fun holdsUnknownFields(courseFolder: Path): Boolean {
        val logFile = courseFolder.resolve(RevisionLogSession.FOLDER).resolve(RevisionLogSession.LOG_FILE)
        return Files.exists(logFile) &&
            RevisionLogCodec.holdsUnknownFields(String(Files.readAllBytes(logFile), Charsets.UTF_8))
    }

    // True when an Entry, or a deleted one's red strokes, is from [from] or from inside it.
    private fun names(
        session: RevisionLogSession,
        from: String,
    ): Boolean =
        (session.entries.map { it.source.documentPath } + session.deletedRedStrokes.keys)
            .any { renamedPath(it, from, from) != null }
}

/**
 * True when [file] is a Revision log whose session here has a change not in the file yet (a save
 * pending or failed): moving its Course folder then would leave that change saving under the old
 * path. A session only held, with everything saved, writes nothing more, so it doesn't stop a move.
 */
fun SharedSessions<RevisionLogSession>.hasUnsavedLog(file: Path): Boolean {
    val logFolder =
        file.parent?.takeIf {
            file.fileName?.toString() == RevisionLogSession.LOG_FILE &&
                it.fileName?.toString() == RevisionLogSession.FOLDER
        }
    val session = logFolder?.parent?.let(::held)
    return session != null && session.status != SaveStatus.SAVED
}
