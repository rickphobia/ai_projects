package com.rickphobia.ricknotes.ink

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.rickphobia.ricknotes.core.session.DocumentSession
import com.rickphobia.ricknotes.core.session.InkSaveFailed
import com.rickphobia.ricknotes.core.session.InkSide
import com.rickphobia.ricknotes.core.session.SaveListener
import com.rickphobia.ricknotes.core.session.SaveStatus
import com.rickphobia.ricknotes.core.session.SessionWarning
import com.rickphobia.ricknotes.core.session.SharedSessions
import com.rickphobia.ricknotes.core.session.VersionFailed
import com.rickphobia.ricknotes.core.session.side
import com.rickphobia.ricknotes.logging.AppLog
import java.io.File
import java.io.IOException

/**
 * A Document session and its save status as Compose state, shared by every Tab of the Document.
 * [revision] counts the changes made to it from any Tab, so the others draw them too.
 */
internal class HeldSession(
    val session: DocumentSession,
    val status: SaveStatusState,
    isShown: (HeldSession) -> Boolean,
) {
    val revision = mutableIntStateOf(0)
    private val opensAndCloses = mutableIntStateOf(0)

    /** Marks a Tab opening or closing so Compose reads whether this Document is shown again. */
    fun tabChanged() {
        synchronized(opensAndCloses) { opensAndCloses.intValue++ }
    }

    /**
     * Its pages, to cut ink from and paste it on.
     *
     * Read both states so Compose checks Redo on the other side of a Cut again whenever this
     * history changes or its last Tab opens or closes; removing either read breaks that.
     */
    val side =
        session.side({
            revision.intValue
            opensAndCloses.intValue
            isShown(this)
        }) { revision.intValue++ }

    /** True while a choice about a Conflict copy is being made, from any Tab. Set on the main thread. */
    val resolving = mutableStateOf(false)
}

/** The app's Document sessions, one per open PDF however many Tabs show it. */
internal object InkSessions {
    private val sessions = SharedSessions<HeldSession>({ it.session }, SaveThread::run)

    /** Slow when the Ink file has to be read: call it off the main thread. */
    fun open(
        pdf: File,
        pageCount: Int,
    ): HeldSession = openSession(pdf, pageCount).also { it.tabChanged() }

    private fun openSession(
        pdf: File,
        pageCount: Int,
    ): HeldSession =
        sessions.open(pdf.toPath()) {
            val status = SaveStatusState(pdf.name)
            val session = DocumentSession.open(pdf.toPath(), pageCount, SaveThread, status)
            session.warnings.forEach {
                AppLog.w("${pdf.name}: $it", (it as? SessionWarning.InkFileUnreadable)?.error)
            }
            session.conflictCopy?.let { AppLog.w("${pdf.name}: found Conflict copy $it; writing waits for a choice") }
            HeldSession(session, status) { sessions.isShown(pdf.toPath(), it) }
        }

    /** A Tab of [pdf] is moving to the other Pane: keeps its session until [close], or false if it isn't open. */
    fun handOver(pdf: File): Boolean = sessions.handOver(pdf.toPath())

    /** Runs [change] on the open [pdf], keeping its session until it is done even if its last Tab closes first. */
    suspend fun <T> keepOpen(
        pdf: File,
        change: suspend () -> T,
    ): T {
        sessions.hold(pdf.toPath())
        try {
            return change()
        } finally {
            close(pdf)
        }
    }

    /** True while a Tab shows [pdf], or its ink from a closed Tab is not yet saved. */
    fun isOpen(pdf: File) = sessions.isOpen(pdf.toPath())

    /** The open Document session of [pdf], for Send to's other Pane; null when no Tab has it open. */
    fun session(pdf: File): DocumentSession? = sessions.held(pdf.toPath())?.session

    /** The pages of the open [pdf] to cut from and paste on; null when no Tab has it open. */
    fun side(pdf: File): InkSide? = sessions.held(pdf.toPath())?.side

    /** One Tab of [pdf] closed: the last one saves its ink and lets the session go once it is saved. */
    fun close(pdf: File) {
        val path = pdf.toPath()
        val held = sessions.held(path)
        sessions.close(path) { saved ->
            if (saved) {
                AppLog.i("closed ${pdf.name}")
            } else {
                AppLog.w("closed ${pdf.name} with ink not yet saved; still retrying")
            }
        }
        held?.tabChanged()
    }
}

/** The session's save status as Compose state, and the save log. */
internal class SaveStatusState(
    private val documentName: String,
    private val logError: (String, Throwable?) -> Unit = AppLog::e,
) : SaveListener {
    // Written from the save thread: Compose state may be set from any thread.
    val current = mutableStateOf(SaveStatus.SAVED)

    override fun statusChanged(status: SaveStatus) {
        current.value = status
    }

    override fun readAgain(
        fileName: String,
        error: IOException,
    ) = AppLog.w("couldn't read $fileName at first; read it again and it worked", error)

    override fun saved(
        fileName: String,
        bytes: Int,
        durationMs: Long,
    ) {
        AppLog.i("saved $fileName: $bytes bytes in $durationMs ms")
    }

    override fun saveFailed(error: InkSaveFailed) {
        logError("save failed for $documentName; will retry", error)
    }

    override fun versionFailed(error: VersionFailed) {
        logError("couldn't take a Version of ${error.fileName}; the save goes on", error)
    }

    override fun versionSkipped(fileName: String) {
        AppLog.d("no Version of $fileName on open: same as the newest")
    }

    override fun changedOnDisk(
        fileName: String,
        conflictCopy: String?,
    ) {
        if (conflictCopy != null) {
            AppLog.w("$fileName changed on disk since it was read; kept it as Conflict copy $conflictCopy")
        } else {
            AppLog.w("$fileName was deleted on disk since it was read; writing it again")
        }
    }
}
