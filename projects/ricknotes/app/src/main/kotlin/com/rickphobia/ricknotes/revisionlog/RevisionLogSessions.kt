package com.rickphobia.ricknotes.revisionlog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import com.rickphobia.ricknotes.core.revisionlog.DueCourse
import com.rickphobia.ricknotes.core.revisionlog.ReviewQueue
import com.rickphobia.ricknotes.core.revisionlog.RevisionLogDamaged
import com.rickphobia.ricknotes.core.revisionlog.RevisionLogRenames
import com.rickphobia.ricknotes.core.revisionlog.RevisionLogSession
import com.rickphobia.ricknotes.core.revisionlog.RevisionLogUnknownFields
import com.rickphobia.ricknotes.core.revisionlog.hasUnsavedLog
import com.rickphobia.ricknotes.core.session.InkSaveFailed
import com.rickphobia.ricknotes.core.session.SaveListener
import com.rickphobia.ricknotes.core.session.SharedSessions
import com.rickphobia.ricknotes.core.session.VersionFailed
import com.rickphobia.ricknotes.ink.SaveThread
import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Path
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicReference

/**
 * The app's Revision log sessions, one per Course folder while any screen uses it, so adding from
 * a Document and rating in Review never race on one log. Each [open] is paired with a [close];
 * after the last close the log is saved on the same background thread as Ink files and the session
 * let go, so the next open reads the log again, with anything the sync app brought down meanwhile.
 */
internal object RevisionLogSessions {
    private val sessions = SharedSessions<RevisionLogSession>({ it }, SaveThread::run)

    /**
     * The session of [courseFolder]'s Revision log, for one more user: [close] it when done. Slow
     * when the log has to be read: call it off the main thread.
     */
    fun open(courseFolder: File): RevisionLogSession =
        sessions.open(courseFolder.toPath()) {
            RevisionLogSession
                .open(
                    courseFolder.toPath(),
                    SaveThread,
                    ZoneId.systemDefault(),
                    SaveLog(courseFolder.name),
                ).also {
                    it.damaged?.let { error ->
                        AppLog.w("Revision log of ${courseFolder.name} is open read-only: ${error.message}")
                    }
                }
        }

    /** One user of [courseFolder]'s Revision log is done; the last one saves it and lets it go. */
    fun close(courseFolder: File) =
        sessions.close(courseFolder.toPath()) { saved ->
            if (!saved) AppLog.w("Revision log of ${courseFolder.name} closed not yet saved; still retrying")
        }

    /** Runs [use] with [courseFolder]'s Revision log session, then closes it. Call it off the main thread. */
    fun <R> using(
        courseFolder: File,
        use: (RevisionLogSession) -> R,
    ): R {
        val session = open(courseFolder)
        try {
            return use(session)
        } finally {
            close(courseFolder)
        }
    }

    /**
     * Every course with Entries due today, from every Revision log in [studyFolder]. The sessions of
     * the courses returned stay open until [closeDue]; the others are closed at once. Walks the
     * Study folder: call it off the main thread.
     */
    fun openDue(studyFolder: File): List<DueCourse> {
        val started = System.nanoTime()
        val opened = mutableListOf<File>()
        val openCounted = { folder: Path -> open(folder.toFile()).also { opened.add(folder.toFile()) } }
        // Every session opened is closed here unless it is returned, even if the walk fails halfway.
        var kept = emptySet<File>()
        try {
            val due =
                ReviewQueue.due(studyFolder.toPath(), openCounted) { folder, error ->
                    AppLog.w("Review left out ${folder.fileName}: ${error.message}")
                }
            kept = due.map { folderOf(studyFolder, it) }.toSet()
            AppLog.i(
                "Review: ${due.sumOf { it.entries.size }} due in ${due.size} courses, " +
                    "found in ${(System.nanoTime() - started) / NANOS_PER_MS} ms",
            )
            return due
        } finally {
            opened.filter { it !in kept }.forEach(::close)
        }
    }

    /** Closes the sessions [openDue] left open for [due]. */
    fun closeDue(
        studyFolder: File,
        due: List<DueCourse>,
    ) = due.forEach { close(folderOf(studyFolder, it)) }

    /** How many Entries are due today in [studyFolder]. Walks the Study folder: call it off the main thread. */
    fun countDue(studyFolder: File): Int {
        val due = openDue(studyFolder)
        closeDue(studyFolder, due)
        return due.sumOf { it.entries.size }
    }

    /**
     * The Document or folder at tree path [from] in [studyFolder] was renamed or moved to [to] in
     * the app: the Entries from it follow it, through these sessions, on the save thread. A log
     * that can't be read, or holds fields this app doesn't know, keeps its old paths and is logged;
     * the rename stands.
     */
    fun followRename(
        studyFolder: File,
        from: String,
        to: String,
    ) = SaveThread.run {
        val carried =
            RevisionLogRenames.follow(
                studyFolder.toPath(),
                from,
                to,
                using = { folder, use -> using(folder.toFile(), use) },
            ) { folder, error ->
                // A damaged log's reason names only its file; any other error's message may hold full paths.
                val why =
                    when (error) {
                        is RevisionLogDamaged, is RevisionLogUnknownFields -> error.message
                        else -> error.javaClass.simpleName
                    }
                AppLog.w("Revision log of ${folder.fileName} kept its old Document paths after a rename: $why")
            }
        AppLog.i("Revision log: $carried Entries followed a rename")
    }

    /**
     * True when [file] is a Revision log whose session has a change not saved yet: moving its
     * Course folder then would leave that change saving under the old path.
     */
    fun isSaving(file: Path): Boolean = sessions.hasUnsavedLog(file)

    /** Saves every open log's changes on the save thread without waiting: for when the app goes to the background. */
    fun saveAllInBackground() {
        val open = sessions.allHeld()
        SaveThread.run { open.forEach { it.saveNow() } }
    }

    // The Course folder [ReviewQueue] opened for [course], which it names by its path inside the Study folder.
    private fun folderOf(
        studyFolder: File,
        course: DueCourse,
    ): File = studyFolder.toPath().resolve(course.courseFolder).toFile()
}

/**
 * What [open] opens, off the main thread, while the caller is composed; [close] runs when it leaves,
 * even if it leaves while [open] is still running.
 */
@Composable
internal fun <T : Any> rememberOpenWhileShown(
    key: Any,
    open: () -> T,
    close: (T) -> Unit,
): State<T?> =
    produceState<T?>(null, key) {
        // Set inside the IO block, so a screen left just as [open] returns still closes what it opened.
        val opened = AtomicReference<T?>(null)
        try {
            value = withContext(Dispatchers.IO) { open().also(opened::set) }
            awaitCancellation()
        } finally {
            opened.get()?.let(close)
        }
    }

private const val NANOS_PER_MS = 1_000_000

// Names the course, never what is in its Entries.
private class SaveLog(
    private val courseName: String,
) : SaveListener {
    override fun readAgain(
        fileName: String,
        error: IOException,
    ) = AppLog.w("couldn't read $fileName of $courseName at first; read it again and it worked", error)

    override fun saved(
        fileName: String,
        bytes: Int,
        durationMs: Long,
    ) {
        AppLog.i("saved $fileName of $courseName: $bytes bytes in $durationMs ms")
    }

    override fun saveFailed(error: InkSaveFailed) {
        AppLog.e("Revision log save failed for $courseName; will retry", error)
    }

    override fun versionFailed(error: VersionFailed) {
        AppLog.w("Revision log Version failed for $courseName", error)
    }

    override fun changedOnDisk(
        fileName: String,
        conflictCopy: String?,
    ) {
        if (conflictCopy != null) {
            AppLog.w("$fileName of $courseName changed on disk since it was read; kept it as $conflictCopy")
        } else {
            AppLog.w("$fileName of $courseName was deleted on disk since it was read; writing it again")
        }
    }
}
