package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.session.AutoSave
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.InkSaveFailed
import com.rickphobia.ricknotes.core.session.SaveListener
import com.rickphobia.ricknotes.core.session.SaveSchedule
import com.rickphobia.ricknotes.core.session.SaveStatus

/** Writes the edits and Sends of one pad on the save thread. */
internal class ScratchSaves(
    private val store: ScratchStore,
    private val clock: Clock,
    private val listener: SaveListener,
) : ScratchSavingSession {
    private val unsaved = mutableMapOf<Int, Question>()
    private val sends = mutableListOf<() -> Unit>()
    private val waiting = mutableListOf<() -> Unit>()
    private var lastSend: Sent? = null

    // Guarded by [unsaved], like the lists above.
    private val schedule = SaveSchedule(clock, ::saveNow)

    private class Sent(
        val question: Question,
        val choice: ScratchSend,
        val tappedMs: Long,
        val timestamp: Long,
    ) {
        var failed = false

        fun isDoubleTap(next: Sent): Boolean =
            !failed && next.question === question && next.choice == choice &&
                next.tappedMs - tappedMs in 0 until ScratchPad.DOUBLE_TAP_MS
    }

    @Volatile
    override var status = SaveStatus.SAVED
        private set(value) {
            if (field != value) {
                field = value
                listener.statusChanged(value)
            }
        }

    fun changed(question: Question) =
        synchronized(unsaved) {
            unsaved[question.id] = question
            if (status != SaveStatus.FAILED) status = SaveStatus.PENDING
            schedule.changed()
        }

    fun send(
        question: Question,
        choice: ScratchSend,
        complete: (Result<SentQuestion>) -> Unit,
    ) {
        val now = clock.nowMs()
        synchronized(unsaved) {
            val last = lastSend
            // The timestamp names the marker, so two sends in one millisecond need two.
            val sent = Sent(question, choice, now, maxOf(now, (last?.timestamp ?: -1) + 1))
            if (last?.isDoubleTap(sent) == true) return
            lastSend = sent
            sends.add { publish(sent, complete) }
        }
        clock.schedule(0, ::sendNow)
    }

    @Suppress("TooGenericExceptionCaught") // Whatever the note throws, the saves behind it must run.
    private fun publish(
        sent: Sent,
        complete: (Result<SentQuestion>) -> Unit,
    ) {
        val result =
            runCatching {
                store.send(sent.question, sent.timestamp, sent.choice)
                SentQuestion(sent.question, sent.choice, sent.timestamp)
            }
        if (result.isFailure) synchronized(unsaved) { sent.failed = true }
        try {
            complete(result)
        } catch (e: Throwable) {
            // As a task of its own it reaches the clock's error report without stopping the saves.
            clock.schedule(0) { throw e }
        }
    }

    @Synchronized
    private fun sendNow() {
        val outgoing = synchronized(unsaved) { takeSends() }
        outgoing.forEach { it() }
    }

    private fun takeSends() = sends.toList().also { sends.clear() }

    override fun whenSaved(close: () -> Unit) {
        synchronized(unsaved) {
            if (unsaved.isNotEmpty()) {
                waiting.add(close)
                return
            }
        }
        close()
    }

    // Serialize writers. Remove only the exact snapshot saved, preserving edits made during IO.
    @Synchronized
    @Suppress("TooGenericExceptionCaught") // Like AutoSave, retain and retry even after an encoding error.
    override fun saveNow() {
        // Even a previously queued fold save must publish tap-time snapshots before newer ink.
        // Take both lists together and retry only edits, never sends.
        val (outgoing, batch) =
            synchronized(unsaved) {
                schedule.started()
                takeSends() to unsaved.values.toList()
            }
        outgoing.forEach { it() }
        var failed = false
        for (question in batch) {
            try {
                store.save(question, clock.nowMs())
                synchronized(unsaved) {
                    if (unsaved[question.id] === question) unsaved.remove(question.id)
                }
            } catch (e: Throwable) {
                failed = true
                listener.saveFailed(InkSaveFailed("${store.folder.fileName}/${question.id}.json", e))
            }
        }
        val ready =
            synchronized(unsaved) {
                if (unsaved.isNotEmpty()) {
                    if (failed) schedule.failed()
                    status = if (failed) SaveStatus.FAILED else SaveStatus.PENDING
                    return
                }
                status = SaveStatus.SAVED
                waiting.toList().also { waiting.clear() }
            }
        ready.forEach { it() }
    }
}
