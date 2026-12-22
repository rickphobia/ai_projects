package com.rickphobia.ricknotes.core.revisionlog

import com.rickphobia.ricknotes.core.studyfolder.CourseFolders
import java.nio.file.Path

/**
 * The Course folders made while the default was three levels in (`Y1/Sem1/EE2001`), before decision
 * 0011 moved it to two. One that holds a Revision log gets a mark, so its log still opens from the
 * tree, its Documents' new Entries still go there, and their Red marks already logged aren't offered again.
 */
object ThreeLevelCourses {
    private const val OLD_COURSE_DEPTH = 3

    // Down to an old Course folder's own `_revision_log` (4), and one more so that it is entered.
    private const val SEARCH_DEPTH = OLD_COURSE_DEPTH + 2

    /**
     * [folders] with those marks added, or null when [studyFolder] itself can't be listed, so it is
     * worth trying again. A folder unmarked by hand stays unmarked.
     */
    fun keep(
        folders: CourseFolders,
        studyFolder: Path,
        onUnsearchable: UnsearchableFolderListener,
    ): CourseFolders? {
        var listed = true
        val withLogs =
            ReviewQueue.courseFoldersWithLogs(studyFolder, SEARCH_DEPTH) { folder, error ->
                if (folder == studyFolder) listed = false
                onUnsearchable(folder, error)
            }
        if (!listed) return null
        return withLogs
            .map { ReviewQueue.relative(studyFolder, it) }
            .filter { CourseFolders.depthOf(it) == OLD_COURSE_DEPTH && it !in folders.unmarked }
            .fold(folders, CourseFolders::mark)
    }
}
