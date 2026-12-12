package com.rickphobia.ricknotes.core.revisionlog

import java.io.IOException
import java.io.UncheckedIOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/** Told about each Revision log a rename couldn't carry: its Entries keep their old paths, and the rename stands. */
typealias RenameNotCarriedListener = (courseFolder: Path, error: Exception) -> Unit

/** Carries the Entries of a renamed or moved Document or folder to its new path (decision 0007). */
object RevisionLogRenames {
    /**
     * The Document or folder at tree path [from] in [studyFolder] was renamed or moved to [to], on
     * disk already: every Revision log that can hold its Entries has their paths changed, through
     * [using], which runs its block with the Course folder's session (the app's shared one, so a
     * log open on a screen takes the change itself instead of saving its old paths back). Those
     * logs are the ones in the folders above [from] and, for a folder, those it carried along. A
     * log that can't be read or searched is told to [onNotCarried] and left as it is. Returns how
     * many Entries changed. Reads files: call it off the main thread.
     */
    fun follow(
        studyFolder: Path,
        from: String,
        to: String,
        using: (courseFolder: Path, use: (RevisionLogSession) -> Unit) -> Unit,
        onNotCarried: RenameNotCarriedListener,
    ): Int {
        var carried = 0
        for (courseFolder in logsHolding(studyFolder, from, to, onNotCarried)) {
            try {
                using(courseFolder) { session ->
                    val damaged = session.damaged
                    if (damaged != null) onNotCarried(courseFolder, damaged) else carried += session.renamed(from, to)
                }
            } catch (e: IOException) {
                onNotCarried(courseFolder, e)
            } catch (e: UncheckedIOException) {
                onNotCarried(courseFolder, e)
            }
        }
        return carried
    }

    // An Entry is in the log of a Course folder at or above its Document, so the logs that can name
    // [from] are in the folders above it, or inside it and now under [to].
    private fun logsHolding(
        studyFolder: Path,
        from: String,
        to: String,
        onNotCarried: RenameNotCarriedListener,
    ): List<Path> {
        val above =
            generateSequence(parentOf(from)) { parentOf(it) }
                .map { studyFolder.resolve(it) }
                .filter { Files.isDirectory(it.resolve(RevisionLogSession.FOLDER), LinkOption.NOFOLLOW_LINKS) }
                .toList()
        val moved = studyFolder.resolve(to)
        if (!Files.isDirectory(moved, LinkOption.NOFOLLOW_LINKS)) return above
        return above + ReviewQueue.courseFoldersWithLogs(moved, onNotCarried)
    }

    // Null for a path at the top of the Study folder: the Study folder itself is never a Course folder.
    private fun parentOf(path: String): String? = path.substringBeforeLast('/', "").takeIf { it.isNotEmpty() }
}
