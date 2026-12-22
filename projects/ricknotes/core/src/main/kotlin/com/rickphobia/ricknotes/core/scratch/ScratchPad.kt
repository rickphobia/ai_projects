package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.session.AutoSave
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.InkContent
import com.rickphobia.ricknotes.core.session.InkHistory
import com.rickphobia.ricknotes.core.session.InkSaveFailed
import com.rickphobia.ricknotes.core.session.SaveListener
import com.rickphobia.ricknotes.core.session.SaveStatus
import com.rickphobia.ricknotes.core.session.SavingSession
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.core.session.StrokeEdit
import java.nio.file.Path
import kotlin.math.ceil

/**
 * One open pad per Document. Only the UI edits histories. The save thread gets immutable
 * Questions so a slow write never blocks the pen or includes half of the next change.
 */
class ScratchPad private constructor(
    store: ScratchStore,
    private val saves: ScratchSaves,
) : ScratchSavingSession by saves {
    private inner class OpenQuestion(
        var question: Question,
        /** On disk, or about to be: only then is its number taken for good. */
        var kept: Boolean,
        var sent: Question? = null,
    ) {
        val history = InkHistory(InkContent(InkFile.empty(1).pages, question.strokes, emptyList()))

        fun edit(
            height: Float = question.heightPt,
            change: (InkHistory) -> Boolean,
        ): Boolean {
            if (!change(history)) return false
            question = question.copy(heightPt = height, strokes = history.strokes)
            kept = true
            saves.changed(question)
            return true
        }
    }

    private val open =
        store.sentAsSaved().let { sent ->
            store.questions().associateTo(sortedMapOf()) {
                it.id to OpenQuestion(it, kept = true, sent = it.takeIf { it.id in sent })
            }
        }
    val ids: List<Int> get() = open.keys.toList()

    /** The Questions that were sent as they are now. */
    val sent: Set<Int> get() = open.filterValues { it.sent === it.question }.keys

    fun question(id: Int): Question = open.getValue(id).question

    /**
     * Capture the Question at the tap. Completion runs on the save thread, never for a double tap,
     * and gets what was sent once its marker is on disk.
     */
    fun send(
        id: Int,
        choice: ScratchSend,
        complete: (Result<SentQuestion>) -> Unit,
    ) {
        val sent = open.getValue(id)
        sent.kept = true
        sent.sent = sent.question
        saves.send(sent.question, choice, complete)
    }

    /** Kept only in memory until its first stroke or send. */
    fun newQuestion(): Int {
        val id = (open.keys.lastOrNull() ?: 0) + 1
        open[id] = OpenQuestion(Question(id, START_HEIGHT_PT, emptyList()), kept = false)
        return id
    }

    /**
     * The page that answers the asked question of [link], made if it has none yet. Like any page it
     * is in memory only until its first stroke or send, so there is one such page at most: another
     * asked question takes its place, and null leaves it blank.
     */
    fun ask(link: AskedLink?): Int {
        val answering = open.values.firstOrNull { link != null && it.question.asked?.askedId == link.askedId }
        if (answering?.kept == true) return answering.question.id
        val id = open.entries.lastOrNull { !it.value.kept }?.key ?: newQuestion()
        open.getValue(id).question = Question(id, START_HEIGHT_PT + (link?.headPt ?: 0f), emptyList(), link)
        return id
    }

    /** Only a kept stroke grows the page. Growing isn't an undo step. */
    fun add(
        id: Int,
        stroke: Stroke,
    ) {
        require(stroke.pageId == PageId.ofPdfPage(0))
        val height = grownHeight(question(id).heightPt, stroke.points.maxOf { it.y })
        open.getValue(id).edit(height) { it.add(stroke) }
    }

    fun erase(
        id: Int,
        strokeIds: Set<StrokeId>,
    ) = open.getValue(id).edit { it.erase(strokeIds) }

    fun edit(
        id: Int,
        strokeIds: Set<StrokeId>,
        edit: StrokeEdit,
    ) = open.getValue(id).edit { it.edit(strokeIds, edit) }

    fun undo(id: Int) = open.getValue(id).edit { it.undo() }

    fun redo(id: Int) = open.getValue(id).edit { it.redo() }

    fun historyState(id: Int): QuestionHistoryState {
        val history = open.getValue(id).history
        return QuestionHistoryState(history.canUndo, history.canRedo)
    }

    companion object {
        const val START_HEIGHT_PT = Paper.HEIGHT_PT.toFloat()
        const val GROW_BY_PT = START_HEIGHT_PT / 2
        const val SAVE_DELAY_MS = AutoSave.SAVE_DELAY_MS
        const val RETRY_DELAY_MS = AutoSave.RETRY_DELAY_MS
        private const val GROW_WITHIN_PT = 150f

        /** The same send of an unchanged Question within this long is a double tap. */
        const val DOUBLE_TAP_MS = 1_000L

        fun grownHeight(
            heightPt: Float,
            yPt: Float,
        ): Float {
            require(yPt.isFinite()) { "pen position $yPt" }
            val extra = (yPt + GROW_WITHIN_PT - heightPt).coerceAtLeast(0f)
            return heightPt + ceil(extra / GROW_BY_PT) * GROW_BY_PT
        }

        /** Reads the pad beside [pdf]. Call off the main thread. */
        fun open(
            pdf: Path,
            clock: Clock,
            listener: SaveListener = object : SaveListener {},
        ): ScratchPad {
            val store = ScratchStore(pdf)
            return ScratchPad(store, ScratchSaves(store, clock, listener))
        }
    }
}

/** Whether Question [id] is a page with nothing on it, not even an asked question. */
fun ScratchPad.isBlank(id: Int): Boolean = question(id).run { strokes.isEmpty() && asked == null }

/** The empty Question to go on to from [id]: itself or the last one if either is empty, or a new one. */
fun ScratchPad.emptyQuestion(id: Int): Int = listOf(id, ids.last()).firstOrNull(::isBlank) ?: ask(null)

/** The Question a panel left at [id] shows again. An empty one was never saved, so it is made again. */
fun ScratchPad.reopen(id: Int): Int {
    val last = ids.lastOrNull()
    return when {
        id in ids -> id
        last == null || id == last + 1 -> newQuestion()
        else -> last
    }
}

data class QuestionHistoryState(
    val canUndo: Boolean,
    val canRedo: Boolean,
)

interface ScratchSavingSession : SavingSession {
    /** Release the Document now if clean, otherwise on the save thread after a successful write. */
    fun whenSaved(close: () -> Unit)
}

private class ScratchSaves(
    private val store: ScratchStore,
    private val clock: Clock,
    private val listener: SaveListener,
) : ScratchSavingSession {
    private val unsaved = mutableMapOf<Int, Question>()
    private val sends = mutableListOf<() -> Unit>()
    private val waiting = mutableListOf<() -> Unit>()
    private var lastSend: Sent? = null
    private var pending: Scheduled? = null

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
            schedule(ScratchPad.SAVE_DELAY_MS)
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

    private fun schedule(delay: Long) {
        pending?.cancel()
        pending = clock.schedule(delay, ::saveNow)
    }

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
                pending?.cancel()
                takeSends() to unsaved.values.toList()
            }
        outgoing.forEach { it() }
        for (question in batch) {
            try {
                store.save(question, clock.nowMs())
                synchronized(unsaved) {
                    if (unsaved[question.id] === question) unsaved.remove(question.id)
                }
            } catch (e: Throwable) {
                listener.saveFailed(InkSaveFailed("${store.folder.fileName}/${question.id}.json", e))
            }
        }
        val ready =
            synchronized(unsaved) {
                if (unsaved.isNotEmpty()) {
                    val failed = batch.any { unsaved[it.id] === it }
                    if (failed) schedule(ScratchPad.RETRY_DELAY_MS)
                    status = if (failed) SaveStatus.FAILED else SaveStatus.PENDING
                    return
                }
                status = SaveStatus.SAVED
                waiting.toList().also { waiting.clear() }
            }
        ready.forEach { it() }
    }
}
