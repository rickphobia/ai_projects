package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.session.AutoSave
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.InkSaveFailed
import com.rickphobia.ricknotes.core.session.PageRect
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
    val handOvers: HandOvers = HandOvers(unsaved, ::changed) { clock.schedule(0, ::saveNow) }
    private val sends = mutableListOf<() -> Unit>()
    private val waiting = mutableListOf<() -> Unit>()
    private val taps = LastTaps()

    // Guarded by this (the @Synchronized monitor of saveNow and sendNow).
    private var savedByAsk: MutableSet<Int>? = null

    // Guarded by [unsaved], like the lists and [taps] above.
    private val schedule = SaveSchedule(clock, ::saveNow)

    @Volatile
    override var lastAskMs = 0L
        private set

    @Volatile
    override var status = SaveStatus.SAVED
        private set(value) {
            if (field != value) {
                field = value
                listener.statusChanged(value)
            }
        }

    fun changed(question: Question): Unit =
        synchronized(unsaved) {
            unsaved[question.id] = question
            handOvers.changed(question)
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
            val sent = taps.tap(question, null, choice, now) ?: return
            // The Send writes the page as it looks, without what is held back.
            if (question.id in handOvers) changed(question)
            sends.add {
                publish(sent, complete) {
                    store.send(question, sent.timestamp, choice)
                    SentQuestion(question, choice, sent.timestamp)
                }
            }
        }
        clock.schedule(0, ::sendNow)
    }

    /**
     * Publishes a circled Ask using [frozen] and [boxPt] at [liftedMs], while saving the newest Question
     * snapshot so writing made after the pen lifted is never lost or overwritten on disk.
     */
    fun askQuestion(
        frozen: Question,
        current: Question,
        boxPt: PageRect,
        liftedMs: Long,
        complete: (Result<SentQuestion>) -> Unit,
    ) {
        synchronized(unsaved) {
            val sent = taps.tap(frozen, null, ScratchSend.ASK, liftedMs, circled = true) ?: return
            if (frozen.id in handOvers) changed(current)
            sends.add {
                publish(sent, complete) {
                    // Read the newest snapshot inside the send so edits queued while waiting are kept too.
                    val latest = synchronized(unsaved) { unsaved[frozen.id] ?: current }
                    val onDisk = handOvers.fileOf(latest)
                    store.askQuestion(frozen, onDisk, boxPt, sent.timestamp)
                    synchronized(unsaved) {
                        if (unsaved[latest.id] === latest) unsaved.remove(latest.id)
                    }
                    savedByAsk?.add(frozen.id)
                    SentQuestion(frozen, ScratchSend.ASK, sent.timestamp, boxPt)
                }
            }
        }
        clock.schedule(0, ::sendNow)
    }

    override fun askPage(
        ask: PageAsk,
        saveInk: () -> Boolean,
        complete: (Result<SentAsk>) -> Unit,
        liftedMs: Long?,
    ) {
        val now = liftedMs ?: clock.nowMs()
        synchronized(unsaved) {
            val sent = taps.tap(null, ask.pageId, ScratchSend.ASK, now, circled = ask.circled) ?: return
            sends.add {
                publish(sent, complete) {
                    if (!saveInk()) throw PageNotSaved()
                    SentAsk(ask, sent.timestamp).also(store::send)
                }
            }
        }
        clock.schedule(0, ::sendNow)
    }

    override fun askItem(
        ask: ItemAsk,
        liftedMs: Long,
        complete: (Result<SentItemAsk>) -> Unit,
    ) {
        synchronized(unsaved) {
            val sent = taps.tap(null, null, ScratchSend.ASK, liftedMs, circled = true) ?: return
            sends.add {
                publish(sent, complete) {
                    SentItemAsk(ask, sent.timestamp).also(store::send)
                }
            }
        }
        clock.schedule(0, ::sendNow)
    }

    override fun signal(
        kind: String,
        questionId: Int?,
        how: GoOn,
        complete: (Result<SentSignal>) -> Unit,
    ) {
        val now = clock.nowMs()
        synchronized(unsaved) {
            val before =
                when (how) {
                    GoOn.DIRECTLY -> taps.latest.filter { now - it.tappedMs in 0 until SEND_IS_RECENT_MS }
                    GoOn.SENT_FIRST -> listOfNotNull(taps.answer)
                    GoOn.SKIPPED -> emptyList()
                }
            val timestamp = taps.timestamp(now)
            // Behind those in the same list, so by then it is known how they went.
            sends.add {
                val after = synchronized(unsaved) { before.firstOrNull { !it.failed } }?.timestamp
                val result =
                    runCatching {
                        if (how == GoOn.SENT_FIRST && before.isNotEmpty() && after == null) throw AnswerNotSent()
                        SentSignal(kind, questionId, after, timestamp).also(store::send)
                    }
                tell(clock, result, complete)
            }
        }
        clock.schedule(0, ::sendNow)
    }

    private fun <T> publish(
        sent: Tap,
        complete: (Result<T>) -> Unit,
        write: () -> T,
    ) {
        val result = runCatching(write)
        if (result.isFailure) {
            synchronized(unsaved) { sent.failed = true }
        } else if (sent.choice == ScratchSend.ASK) {
            lastAskMs = sent.timestamp
        }
        tell(clock, result, complete)
    }

    @Synchronized
    private fun sendNow() {
        val outgoing = synchronized(unsaved) { sends.toList().also { sends.clear() } }
        outgoing.forEach { it() }
    }

    override fun whenSaved(close: () -> Unit) {
        synchronized(unsaved) {
            if (unsaved.isNotEmpty() || !handOvers.isEmpty) {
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
                val taken = sends.toList()
                sends.clear()
                taken to unsaved.values.map { it to handOvers.fileOf(it) }
            }
        val asked = runRecordingAsked(outgoing) { savedByAsk = it }
        var failed = false
        for ((question, onDisk) in batch.filterNot { it.first.id in asked }) {
            // A successful Ask in this run already wrote the newest Question; leave newer edits in unsaved.
            try {
                store.save(onDisk, clock.nowMs())
                synchronized(unsaved) {
                    if (unsaved[question.id] === question) unsaved.remove(question.id)
                }
            } catch (e: Throwable) {
                failed = true
                listener.saveFailed(InkSaveFailed("${store.folder.fileName}/${question.id}.json", e))
            }
        }
        handOvers.takeSaved().forEach { it() }
        val ready =
            synchronized(unsaved) {
                if (unsaved.isNotEmpty() || !handOvers.isEmpty) {
                    if (failed) schedule.failed()
                    status = if (failed) SaveStatus.FAILED else SaveStatus.PENDING
                    return
                }
                status = SaveStatus.SAVED
                val listeners = waiting.toList()
                waiting.clear()
                listeners
            }
        ready.forEach { it() }
    }

    companion object {
        /** A reader waits this long for the Send a Next names, so an older one isn't worth naming. */
        const val SEND_IS_RECENT_MS = 120_000L
    }
}

@Suppress("TooGenericExceptionCaught") // Whatever the note throws, the saves behind it must run.
private fun <T> tell(
    clock: Clock,
    result: Result<T>,
    complete: (Result<T>) -> Unit,
) = try {
    complete(result)
} catch (e: Throwable) {
    // As a task of its own it reaches the clock's error report without stopping the saves.
    clock.schedule(0) { throw e }
    Unit
}

private fun runRecordingAsked(
    outgoing: List<() -> Unit>,
    setAsked: (MutableSet<Int>?) -> Unit,
): Set<Int> {
    val asked = mutableSetOf<Int>()
    setAsked(asked)
    try {
        outgoing.forEach { it() }
    } finally {
        setAsked(null)
    }
    return asked
}
