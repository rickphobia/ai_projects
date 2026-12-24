package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.AutoSave
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.HeldBack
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

    // By Question, what its file still holds of a Cut, and the Question as it shows now.
    private val heldBack = mutableMapOf<Int, HeldBack>()
    private val holding = mutableMapOf<Int, Question>()
    private val onceSaved = mutableListOf<Pair<Int, () -> Unit>>()
    private val sends = mutableListOf<() -> Unit>()
    private val waiting = mutableListOf<() -> Unit>()
    private val taps = LastTaps()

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

    fun changed(question: Question) =
        synchronized(unsaved) {
            unsaved[question.id] = question
            if (question.id in heldBack) holding[question.id] = question
            if (status != SaveStatus.FAILED) status = SaveStatus.PENDING
            schedule.changed()
        }

    /** These leave Question [id] with its next change, but not its file before [letGo]. */
    fun holdBack(
        id: Int,
        leaving: List<Stroke>,
    ) = synchronized(unsaved) { heldBack.getOrPut(id) { HeldBack() }.add(leaving) }

    fun letGo(
        id: Int,
        ids: Set<StrokeId>,
    ) = synchronized(unsaved) {
        val held = heldBack[id] ?: return@synchronized
        held.letGo(ids)
        if (!held.isEmpty) return@synchronized
        heldBack.remove(id)
        holding.remove(id)?.let(::changed)
    }

    /** Runs [action] once every change made so far to Question [id] is on disk. */
    fun whenSaved(
        id: Int,
        action: () -> Unit,
    ) {
        synchronized(unsaved) {
            if (id in unsaved) {
                onceSaved.add(id to action)
                return
            }
        }
        action()
    }

    fun saveSoon() {
        clock.schedule(0, ::saveNow)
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
            if (question.id in heldBack) changed(question)
            sends.add {
                publish(sent, complete) {
                    store.send(question, sent.timestamp, choice)
                    SentQuestion(question, choice, sent.timestamp)
                }
            }
        }
        clock.schedule(0, ::sendNow)
    }

    override fun askPage(
        ask: PageAsk,
        saveInk: () -> Boolean,
        complete: (Result<SentAsk>) -> Unit,
    ) {
        val now = clock.nowMs()
        synchronized(unsaved) {
            val sent = taps.tap(null, ask.pageId, ScratchSend.ASK, now) ?: return
            sends.add {
                publish(sent, complete) {
                    if (!saveInk()) throw PageNotSaved()
                    SentAsk(ask, sent.timestamp).also(store::send)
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
                tell(result, complete)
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
        tell(result, complete)
    }

    @Suppress("TooGenericExceptionCaught") // Whatever the note throws, the saves behind it must run.
    private fun <T> tell(
        result: Result<T>,
        complete: (Result<T>) -> Unit,
    ) = try {
        complete(result)
    } catch (e: Throwable) {
        // As a task of its own it reaches the clock's error report without stopping the saves.
        clock.schedule(0) { throw e }
        Unit
    }

    @Synchronized
    private fun sendNow() {
        val outgoing = synchronized(unsaved) { takeSends() }
        outgoing.forEach { it() }
    }

    private fun takeSends() = sends.toList().also { sends.clear() }

    override fun whenSaved(close: () -> Unit) {
        synchronized(unsaved) {
            if (unsaved.isNotEmpty() || heldBack.isNotEmpty()) {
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
                takeSends() to unsaved.values.map { it to it.withHeldBack() }
            }
        outgoing.forEach { it() }
        var failed = false
        for ((question, onDisk) in batch) {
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
        synchronized(unsaved) { takeSaved() }.forEach { it() }
        val ready =
            synchronized(unsaved) {
                if (unsaved.isNotEmpty() || heldBack.isNotEmpty()) {
                    if (failed) schedule.failed()
                    status = if (failed) SaveStatus.FAILED else SaveStatus.PENDING
                    return
                }
                status = SaveStatus.SAVED
                waiting.toList().also { waiting.clear() }
            }
        ready.forEach { it() }
    }

    private fun Question.withHeldBack() = heldBack[id]?.let { copy(strokes = it.with(strokes)) } ?: this

    private fun takeSaved(): List<() -> Unit> {
        val (saved, open) = onceSaved.partition { it.first !in unsaved }
        onceSaved.clear()
        onceSaved.addAll(open)
        return saved.map { it.second }
    }

    companion object {
        /** A reader waits this long for the Send a Next names, so an older one isn't worth naming. */
        const val SEND_IS_RECENT_MS = 120_000L
    }
}
