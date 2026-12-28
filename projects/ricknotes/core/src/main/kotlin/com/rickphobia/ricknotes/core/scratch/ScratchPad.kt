package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.session.AutoSave
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.FileReading
import com.rickphobia.ricknotes.core.session.InkContent
import com.rickphobia.ricknotes.core.session.InkHistory
import com.rickphobia.ricknotes.core.session.InkIds
import com.rickphobia.ricknotes.core.session.InkSide
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.SaveListener
import com.rickphobia.ricknotes.core.session.SavingSession
import com.rickphobia.ricknotes.core.session.SideInk
import com.rickphobia.ricknotes.core.session.StrokeEdit
import com.rickphobia.ricknotes.core.session.hasRedo
import com.rickphobia.ricknotes.core.session.ids
import com.rickphobia.ricknotes.core.session.redoNext
import com.rickphobia.ricknotes.core.session.undoLast
import java.nio.file.Path
import kotlin.math.ceil

/**
 * One open pad per Document. Only the UI edits histories. The save thread gets immutable
 * Questions so a slow write never blocks the pen or includes half of the next change.
 */
class ScratchPad private constructor(
    store: ScratchStore,
    internal val saves: ScratchSaves,
) : ScratchSavingSession by saves {
    internal inner class OpenQuestion(
        var question: Question,
        /** On disk, or about to be: only then is its number taken for good. */
        var kept: Boolean,
        /** As it was when last sent as an answer. The save thread takes it back if that Send fails. */
        @Volatile var sent: Question? = null,
    ) : SideInk {
        val history = InkHistory(InkContent(InkFile.empty(1).pages, question.strokes, emptyList()))
        override val canChange get() = true
        override val assets = null

        /** Only new strokes grow the page. Growing isn't an undo step. */
        override fun edit(change: (InkHistory) -> Boolean): Boolean {
            val before = question.strokes.ids()
            if (!change(history)) return false
            val lowest = history.strokes.filter { it.id !in before }.maxOfOrNull { new -> new.points.maxOf { it.y } }
            val height = lowest?.let { grownHeight(question.heightPt, it) } ?: question.heightPt
            question = question.copy(heightPt = height, strokes = history.strokes)
            kept = true
            saves.changed(question)
            return true
        }

        override fun <T> read(look: (InkHistory) -> T): T = look(history)

        override fun giveUp(
            ids: InkIds,
            change: (InkHistory) -> Boolean,
        ): Boolean {
            saves.handOvers.holdBack(question.id, question.strokes.filter { it.id in ids.strokes })
            return edit(change)
        }

        override fun letGo(ids: InkIds) = saves.handOvers.letGo(question.id, ids.strokes)

        override fun whenSaved(action: () -> Unit) = saves.handOvers.whenSaved(question.id, action)

        override fun saveSoon() = saves.handOvers.saveSoon()
    }

    internal val open =
        store.sentAsSaved().let { sent ->
            store.questions().associateTo(sortedMapOf()) {
                it.id to OpenQuestion(it, kept = true, sent = it.takeIf { it.id in sent })
            }
        }
    val ids: List<Int> get() = open.keys.toList()

    /** The Questions that were sent as they are now. */
    val sent: Set<Int> get() = open.filterValues { it.sent === it.question }.keys

    /** The Questions whose numbers are taken for good. */
    val kept: Set<Int> get() = open.filterValues { it.kept }.keys

    /** Each Question as it was last sent. After a restart, only those still as they were then. */
    val lastSent: Map<Int, Question>
        get() = open.mapNotNull { (id, it) -> it.sent?.let { sent -> id to sent } }.toMap()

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
        val question = sent.question
        val before = sent.sent
        val isAnswer = choice.isAnswer
        sent.kept = true
        if (isAnswer) sent.sent = question
        saves.send(question, choice) { result ->
            // Not sent after all, so its page must not give way to the next question.
            if (isAnswer && result.isFailure && sent.sent === question) sent.sent = before.takeIf { it !== question }
            complete(result)
        }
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

    fun add(
        id: Int,
        stroke: Stroke,
    ) {
        require(stroke.pageId == PageId.ofPdfPage(0))
        open.getValue(id).edit { it.add(stroke) }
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

    /** False if there is nothing to take back, or it is a Cut whose other side is closed now or lost its page. */
    fun undo(id: Int) = open.getValue(id).undoLast()

    fun redo(id: Int) = open.getValue(id).redoNext()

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
            val store = ScratchStore(pdf, FileReading.DISK, listener::readAgain)
            return ScratchPad(store, ScratchSaves(store, clock, listener))
        }
    }
}

/**
 * Sends a circled Ask for [frozen] (captured when the pen lifted at [liftedMs] with [boxPt]).
 * Saves the current Question on disk so writing added during the Undo window is never overwritten,
 * while the marker and result keep [frozen]. Never counts as an answer.
 */
fun ScratchPad.askQuestion(
    frozen: Question,
    boxPt: PageRect,
    liftedMs: Long,
    complete: (Result<SentQuestion>) -> Unit,
) {
    val entry = open.getValue(frozen.id)
    entry.kept = true
    saves.askQuestion(frozen, entry.question, boxPt, liftedMs, complete)
}

/** Question [id] as a side to cut from and paste on, as long as [isShown]. */
fun ScratchPad.side(
    id: Int,
    isShown: () -> Boolean,
    changed: () -> Unit,
) = InkSide(open.getValue(id), isShown, changed)

fun ScratchPad.historyState(id: Int): QuestionHistoryState =
    open.getValue(id).run { QuestionHistoryState(read { it.canUndo }, hasRedo) }

/** Whether Question [id] is a page with nothing on it, not even an asked question. */
fun ScratchPad.isBlank(id: Int): Boolean = question(id).run { strokes.isEmpty() && asked == null }

/**
 * Whether Question [id] has ink its last Send didn't have. After a restart one changed since then
 * counts whole, as only the time of its last Send is known.
 */
fun ScratchPad.hasUnsentWriting(id: Int): Boolean {
    val had = lastSent[id]?.strokes.orEmpty().associateBy { it.id }
    return question(id).strokes.any { had[it.id] != it }
}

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

    /**
     * Tells the study chat [kind], [NEXT] or [STOP], at Question [questionId], if one is on the screen. [complete]
     * runs on the save thread, as for a Send, and after those of the Sends before it.
     */
    fun signal(
        kind: String,
        questionId: Int?,
        how: GoOn,
        complete: (Result<SentSignal>) -> Unit,
    )

    /** When the student last asked something here, on a Question or a page, since the pad was opened. 0: never. */
    val lastAskMs: Long

    /**
     * Asks about a page of the Document. [saveInk] saves that page's ink first, on the save thread, and
     * tells whether it is on disk: without it there is no marker. [complete] runs as for a Send, never
     * for a double tap.
     */
    fun askPage(
        ask: PageAsk,
        saveInk: () -> Boolean,
        complete: (Result<SentAsk>) -> Unit,
        liftedMs: Long? = null,
    )

    /**
     * Asks about a circled item in the AI panel. [complete] runs on the save thread once the marker
     * is on disk.
     */
    fun askItem(
        ask: ItemAsk,
        liftedMs: Long,
        complete: (Result<SentItemAsk>) -> Unit,
    )
}
