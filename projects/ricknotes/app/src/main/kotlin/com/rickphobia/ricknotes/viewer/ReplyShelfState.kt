package com.rickphobia.ricknotes.viewer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.scratch.Replies
import com.rickphobia.ricknotes.core.scratch.RepliesSeen
import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Path

private const val LOOK_INTERVAL_MS = 2_000L

/** The two rows of Replies below a Question. */
internal enum class ReplyRow { QUESTION, LOOSE }

/**
 * The Replies beside the Document at [path], with those in [received] that the sync hasn't brought
 * yet, and which row of them is unfolded: one at most.
 */
internal class ReplyShelfState(
    path: String,
    received: Path? = null,
    private val log: (String, Throwable?) -> Unit = { text, e -> if (e == null) AppLog.i(text) else AppLog.w(text, e) },
) {
    private val name = File(path).name
    private val folder =
        Replies(File(path).toPath(), received) { file, e -> log("couldn't read Reply ${file.path.fileName}", e) }
    var seen by mutableStateOf(RepliesSeen())
        private set
    var open by mutableStateOf<ReplyRow?>(ReplyRow.QUESTION)
        private set
    private var failed = false

    fun toggle(row: ReplyRow) {
        open = row.takeIf { open != row }
    }

    /**
     * Looks again and again until cancelled, so a Reply shows soon after the sync brings it. Looking
     * is one short listing, and nothing tells the app for certain what a sync app wrote.
     */
    suspend fun watch() {
        while (true) {
            look()
            delay(LOOK_INTERVAL_MS)
        }
    }

    /** Looks once, and tells whether that worked. */
    suspend fun look(): Boolean {
        try {
            val now = withContext(Dispatchers.IO) { folder.look() }
            if (now.replies.size != seen.replies.size) log("$name has ${now.replies.size} Replies", null)
            seen = now
            failed = false
        } catch (e: IOException) {
            // What was seen stays. Logged once, not at every look.
            if (!failed) log("couldn't look for Replies to $name", e)
            failed = true
        }
        return !failed
    }
}
