package com.rickphobia.ricknotes.viewer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.scratch.AskedLink
import com.rickphobia.ricknotes.core.scratch.Question
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.WritingSide
import com.rickphobia.ricknotes.core.scratch.emptyQuestion
import com.rickphobia.ricknotes.core.scratch.historyState
import com.rickphobia.ricknotes.core.scratch.isBlank
import com.rickphobia.ricknotes.core.scratch.reopen
import com.rickphobia.ricknotes.core.scratch.side
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.InkSide
import com.rickphobia.ricknotes.core.session.SharedSessions
import com.rickphobia.ricknotes.ink.PagePlace
import com.rickphobia.ricknotes.ink.PenHold
import com.rickphobia.ricknotes.ink.SaveStatusState
import com.rickphobia.ricknotes.ink.copiedInk
import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import java.io.File
import java.nio.file.Path

/** The pad of the Document at [path]. [pads] says whether a Tab has it open; null: always, for a pad on its own. */
internal class OpenPad(
    private val path: Path,
    val clock: Clock,
    private val pads: SharedSessions<OpenPad>? = null,
) {
    val status = SaveStatusState("${path.fileName}.scratch")
    val pad = ScratchPad.open(path, clock, status)
    var revision by mutableIntStateOf(0)
    private val opensAndCloses = mutableIntStateOf(0)
    private val sides = mutableMapOf<Int, InkSide>()

    /** Marks a Tab opening or closing so Compose reads whether this pad is shown again. */
    fun tabChanged() {
        synchronized(opensAndCloses) { opensAndCloses.intValue++ }
    }

    /** Question [number], to cut ink from and paste it on. */
    fun side(number: Int): InkSide =
        sides.getOrPut(number) {
            // Read both states so Compose checks Redo on the other side of a Cut again whenever this
            // pad's history changes or its last Tab opens or closes; removing either read breaks that.
            pad.side(number, {
                revision
                opensAndCloses.intValue
                pads == null || pads.isShown(path, this)
            }) { revision++ }
        }

    /** The same Question whenever it is asked for, also after its Document was closed and opened; null while closed. */
    fun finder(number: Int): () -> InkSide? {
        val open = pads ?: return { side(number) }
        val from = path
        return { open.held(from)?.takeIf { number in it.pad.ids }?.side(number) }
    }
}

/** Where each Question is scrolled and zoomed to. Reading one does not redraw the reader when it moves. */
internal class QuestionScrolls {
    private val places = mutableMapOf<Int, QuestionPlace>()
    private var changes by mutableIntStateOf(0)

    /** Where these Questions show, one at a time. */
    val place = PagePlace()

    /** The same for the asked question at the top of each, which moves by itself. Forgotten with the panel. */
    val asked: QuestionScrolls by lazy { QuestionScrolls() }

    operator fun get(question: Int): QuestionPlace = places[question] ?: QuestionPlace()

    operator fun set(
        question: Int,
        place: QuestionPlace,
    ) {
        if (places.put(question, place) != place) changes++
    }

    /** Like [get], but Compose reads it again after every move. */
    fun watch(question: Int): QuestionPlace = changes.let { this[question] }
}

/**
 * The scratch panel of [pane]'s Tab on the Document at [path]: open or folded, its Question and scrolls,
 * and whether the AI panel is on, restored from [views]. Beside the AI panel the scratch panel takes the
 * page's place when open, and gives it back when folded.
 * The pad itself is shared with the Document's other Tabs.
 */
internal class ScratchPanelState(
    internal val path: String,
    internal val pane: Int,
    private val pads: SharedSessions<OpenPad>,
    val clock: Clock,
    internal val views: ScratchViews,
    private val log: (String, Throwable?) -> Unit = { text, e -> if (e == null) AppLog.i(text) else AppLog.e(text, e) },
) {
    private val left = views.load(path, pane)
    var expanded by mutableStateOf(left?.open == true)
        private set

    var aiOpen by mutableStateOf(left?.aiOpen == true)
        private set

    /** The side showing beside the AI panel. */
    val side: WritingSide get() = if (expanded) WritingSide.SCRATCH_PAD else WritingSide.PAGE

    val showsPage: Boolean get() = !aiOpen || side == WritingSide.PAGE

    /** Whether the pad should be held: from the first opening on, folded too. */
    var wanted by mutableStateOf(left != null)
        private set

    /** The open pad, only while this panel holds it: a closed one must never be written to. */
    var held by mutableStateOf<OpenPad?>(null)
        private set
    var failed by mutableStateOf(false)
        private set

    /** Called when a tap leaves this Pane with neither the AI panel nor the scratch pad open. */
    var onAllClosed: () -> Unit = {}

    /** Waits to open the AI panel on the page while the pen is busy, testable without Compose. */
    val pendingAiOpen = PendingAiOpen(::openAiOnPage)

    private var question by mutableIntStateOf(left?.question ?: 0)
    val scrolls = QuestionScrolls()

    /** The Question showing. Every switch to another comes through here. */
    var selected: Int
        get() = question
        set(number) {
            question = number
            PenHold.switched(scrolls.place, number)
        }

    init {
        left?.let { scrolls[it.question] = it.place }
    }

    fun open() {
        pendingAiOpen.cancel()
        expanded = true
        wanted = true
    }

    fun fold() {
        pendingAiOpen.cancel()
        expanded = false
        // Opening the panel again then tries a pad that failed to load once more.
        if (failed) wanted = false
        if (!aiOpen) onAllClosed()
    }

    fun toggleAi() {
        pendingAiOpen.cancel()
        aiOpen = !aiOpen
        // An asked question needs the pad, also while the page shows.
        if (aiOpen) wanted = true
        if (!aiOpen && !expanded) onAllClosed()
    }

    /** Opens the AI panel with the Document's page showing beside it (for a page Ask's Lesson). */
    fun openAiOnPage() {
        pendingAiOpen.cancel()
        aiOpen = true
        wanted = true
        expanded = false
    }

    /** Opens the pad and holds it until cancelled. */
    @Suppress("TooGenericExceptionCaught") // A damaged Question or storage failure must leave the Document usable.
    suspend fun hold() {
        val pdf = File(path).toPath()
        failed = false

        fun close(opened: OpenPad) {
            pads.close(pdf) { log("closed scratch pad for ${pdf.fileName}, saved=$it", null) }
            opened.tabChanged()
        }
        try {
            openOrClose(
                Dispatchers.IO,
                { pads.open(pdf) { OpenPad(pdf, clock, pads) }.also { it.tabChanged() } },
                { opened ->
                    selected = opened.pad.reopen(selected)
                    opened.revision++
                    held = opened
                },
                ::close,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("couldn't open scratch pad for ${pdf.fileName}", e)
            failed = true
            return
        }
        try {
            log("opened scratch pad for ${pdf.fileName}, ${held?.pad?.ids?.size} Questions", null)
            awaitCancellation()
        } finally {
            val opened = checkNotNull(held)
            held = null
            close(opened)
        }
    }

    /** The asked question the page showing answers, if any. */
    val link: AskedLink? get() = held?.pad?.question(selected)?.asked

    // As it was when Next passed it, so any change since makes it a page in use again.
    private var passed: Question? = null

    /** Whether another page may take the place of this one: it is blank, sent as it is, or passed so. */
    val givesWay: Boolean
        get() {
            val pad = held?.pad ?: return false
            return pad.isBlank(selected) || selected in pad.sent || pad.question(selected) === passed
        }

    val hasNoInk: Boolean get() = held?.run { pad.question(selected).strokes.isEmpty() } == true

    /** Next goes on from the page showing, whatever is on it. */
    fun pass() {
        passed = held?.pad?.question(selected)
    }

    /** Shows the page that answers the asked question of [link], from the top and as wide as the panel. */
    fun showAsked(link: AskedLink) {
        val current = held ?: return
        selected = current.pad.ask(link)
        scrolls[selected] = QuestionPlace()
        scrolls.asked[selected] = QuestionPlace()
        current.revision++
    }

    /** The asked question on the page showing turned out another height. A page with ink stays as it is. */
    fun refit(link: AskedLink) {
        val current = held ?: return
        val isPassed = current.pad.question(selected) === passed
        current.pad.ask(link)
        if (isPassed) pass()
        current.revision++
    }

    fun view() = ScratchView(expanded, selected, scrolls.watch(selected), aiOpen)
}

internal fun ScratchPanelState.keepView() = views.save(path, pane, view())

/** Goes on to an empty Question. */
internal fun ScratchPanelState.startQuestion() {
    val current = held ?: return
    selected = current.pad.emptyQuestion(selected)
    current.revision++
}

/** The undo history of the Question showing, or null while none is. */
internal fun ScratchPanelState.history(): UndoHistory? = held?.takeIf { expanded }?.history(selected)

/** The undo history of Question [number], for the toolbar's buttons and for taps on the Question. */
internal fun OpenPad.history(number: Int): UndoHistory {
    // Read so the buttons follow every change to the pad.
    val state = revision.let { pad.historyState(number) }
    val side = side(number)
    return UndoHistory(state.canUndo || copiedInk.canGiveUp(side), state.canRedo, {
        val undone = copiedInk.giveUp(side) || pad.undo(number)
        revision++
        undone
    }, {
        pad.redo(number)
        revision++
    })
}
