package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.InkContent
import com.rickphobia.ricknotes.core.session.InkHistory
import com.rickphobia.ricknotes.core.session.InkSaveFailed
import com.rickphobia.ricknotes.core.session.SaveListener
import com.rickphobia.ricknotes.core.session.SaveStatus
import com.rickphobia.ricknotes.core.session.Scheduled
import java.nio.file.Path

/**
 * A Document's Scratch pad while the screen shows it: its Questions, each with its own undo
 * history, saved through [ScratchStore] [SAVE_DELAY_MS] after the last change or at once on
 * [saveNow]. A failed save keeps the changes in memory and is tried again every [RETRY_DELAY_MS].
 *
 * Changes are made on one thread (the screen's); saves run on [clock]'s. Undo and redo live only
 * in memory, like a Document's.
 */
@Suppress("TooManyFunctions") // One function per change, like DocumentSession.
class ScratchPad private constructor(
    private val store: ScratchStore,
    private val clock: Clock,
    private val listener: SaveListener,
    loaded: List<Question>,
) {
    private val lock = Any()

    // Held for a whole save, so two saves never write the same file at once.
    private val writing = Any()
    private val open = loaded.associateTo(sortedMapOf()) { it.id to OpenQuestion(it) }
    private val unsaved = mutableSetOf<Int>()
    private var pendingSave: Scheduled? = null
    private var currentStatus = SaveStatus.SAVED
    private val fileName = "${store.folder.fileName}"

    /** The Questions' numbers, lowest first. */
    val ids: List<Int> get() = synchronized(lock) { open.keys.toList() }

    val status: SaveStatus get() = synchronized(lock) { currentStatus }

    /** Question [id] as it is now. */
    fun question(id: Int): Question = synchronized(lock) { openQuestion(id).question() }

    /** Starts the next number, one empty A4 page tall, and returns its number. */
    fun newQuestion(): Int =
        synchronized(lock) {
            val id = (open.keys.maxOrNull() ?: 0) + 1
            open[id] = OpenQuestion(Question(id, START_HEIGHT_PT, emptyList()))
            changed(id)
            id
        }

    fun add(
        id: Int,
        stroke: Stroke,
    ) = edit(id) { it.history.add(stroke) }

    /** Erases the strokes with these IDs as one undo step; false if none is on the Question. */
    fun erase(
        id: Int,
        strokeIds: Set<StrokeId>,
    ): Boolean = edit(id) { it.history.erase(strokeIds) }

    fun undo(id: Int): Boolean = edit(id) { it.history.undo() }

    fun redo(id: Int): Boolean = edit(id) { it.history.redo() }

    fun canUndo(id: Int): Boolean = synchronized(lock) { openQuestion(id).history.canUndo }

    fun canRedo(id: Int): Boolean = synchronized(lock) { openQuestion(id).history.canRedo }

    /**
     * The pen is at [yPt] on Question [id]: grows its page if that is near the bottom. Growing is
     * not an undo step, so the room stays when the ink is undone. True if it grew.
     */
    fun reach(
        id: Int,
        yPt: Float,
    ): Boolean =
        edit(id) { question ->
            val grown = grownHeight(question.heightPt, yPt)
            (grown > question.heightPt).also { if (it) question.heightPt = grown }
        }

    /** Saves every change now, for when the panel folds, the app goes to the background or the Document closes. */
    fun saveNow() {
        synchronized(lock) {
            pendingSave?.cancel()
            pendingSave = null
        }
        save()
    }

    private fun edit(
        id: Int,
        change: (OpenQuestion) -> Boolean,
    ): Boolean =
        synchronized(lock) {
            change(openQuestion(id)).also { if (it) changed(id) }
        }

    private fun openQuestion(id: Int): OpenQuestion = requireNotNull(open[id]) { "no Question $id" }

    // Call with [lock] held.
    private fun changed(id: Int) {
        unsaved.add(id)
        scheduleSave(SAVE_DELAY_MS)
        if (currentStatus != SaveStatus.FAILED) setStatus(SaveStatus.PENDING)
    }

    // Catches every Throwable, as AutoSave does: the Questions stay in memory, so retrying keeps them.
    @Suppress("TooGenericExceptionCaught")
    private fun save() {
        synchronized(writing) {
            val questions =
                synchronized(lock) {
                    unsaved.map { openQuestion(it).question() }.also { unsaved.clear() }
                }
            if (questions.isEmpty()) return
            val failed = mutableListOf<Question>()
            for (question in questions) {
                try {
                    store.save(question, clock.nowMs())
                } catch (e: Throwable) {
                    failed.add(question)
                    listener.saveFailed(InkSaveFailed("$fileName/${question.id}.json", e))
                }
            }
            synchronized(lock) {
                unsaved.addAll(failed.map { it.id })
                when {
                    failed.isNotEmpty() -> scheduleSave(RETRY_DELAY_MS).also { setStatus(SaveStatus.FAILED) }
                    unsaved.isEmpty() -> setStatus(SaveStatus.SAVED)
                    else -> setStatus(SaveStatus.PENDING)
                }
            }
        }
    }

    // Call with [lock] held.
    private fun scheduleSave(delayMs: Long) {
        pendingSave?.cancel()
        pendingSave =
            clock.schedule(delayMs) {
                synchronized(lock) { pendingSave = null }
                save()
            }
    }

    // Call with [lock] held.
    private fun setStatus(status: SaveStatus) {
        if (status == currentStatus) return
        currentStatus = status
        listener.statusChanged(status)
    }

    private class OpenQuestion(
        loaded: Question,
    ) {
        val id = loaded.id
        var heightPt = loaded.heightPt
        val history = InkHistory(InkContent(InkFile.empty(1).pages, loaded.strokes, emptyList()))

        fun question() = Question(id, heightPt, history.strokes)
    }

    companion object {
        /** A Question is as wide as an A4 page, in PDF points. */
        const val WIDTH_PT = 595f

        /** A new Question is one A4 page tall. */
        const val START_HEIGHT_PT = 842f

        /** The page grows once the pen comes this close to its bottom. */
        const val GROW_WITHIN_PT = 150f

        /** How much the page grows each time: half an A4 page. */
        const val GROW_BY_PT = 421f

        const val SAVE_DELAY_MS = 2_000L
        const val RETRY_DELAY_MS = 10_000L

        /** The page height that keeps [yPt] at least [GROW_WITHIN_PT] above the bottom. */
        fun grownHeight(
            heightPt: Float,
            yPt: Float,
        ): Float {
            require(yPt.isFinite()) { "pen position $yPt" }
            var height = heightPt
            while (yPt > height - GROW_WITHIN_PT) height += GROW_BY_PT
            return height
        }

        /** Reads the pad beside [pdf]. Slow: call it off the main thread. */
        fun open(
            pdf: Path,
            clock: Clock,
            listener: SaveListener = object : SaveListener {},
        ): ScratchPad {
            val store = ScratchStore(pdf)
            return ScratchPad(store, clock, listener, store.questions())
        }
    }
}
