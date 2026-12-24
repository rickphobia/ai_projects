package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File

internal const val KEPT_MINE = "kept mine; the Conflict copy went into Versions"
internal const val KEPT_OTHER = "kept the other; the Ink file went into Versions"

/**
 * Makes one choice about the Conflict copy of [pdf]: [resolve] moves the files off the main thread, then
 * [follow] draws the ink that was kept. Does nothing while another choice is being made, from any Tab. Call
 * it on the main thread.
 *
 * Finished even if the caller goes: the warning leaves the screen, and its scope ends, as soon as the session
 * has no Conflict copy. Stopped there, the page would go on showing the ink that wasn't kept.
 */
internal suspend fun HeldSession.resolveConflict(
    pdf: File,
    outcome: String,
    resolve: () -> Unit,
    follow: () -> Unit,
) {
    val copy = session.conflictCopy
    if (copy == null || resolving.value) return
    resolving.value = true
    try {
        withContext(NonCancellable) {
            InkSessions.keepOpen(pdf) {
                withContext(Dispatchers.IO) { resolve() }
                AppLog.i("${pdf.name}: Conflict copy $copy: $outcome")
                session.warnings.forEach { AppLog.w("${pdf.name}: $it") }
                follow()
            }
        }
    } finally {
        resolving.value = false
    }
}
