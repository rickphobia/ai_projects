package com.rickphobia.ricknotes.viewer

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleStartEffect
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.adapters.settings.SharedPreferencesScratchViews
import com.rickphobia.ricknotes.adapters.settings.SharedPreferencesSettingsSource
import com.rickphobia.ricknotes.core.scratch.AiItems
import com.rickphobia.ricknotes.core.scratch.Asks
import com.rickphobia.ricknotes.core.scratch.Lessons
import com.rickphobia.ricknotes.core.scratch.ReceivedItems
import com.rickphobia.ricknotes.core.scratch.Rest
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.scratch.WritingSide
import com.rickphobia.ricknotes.core.session.SaveStatus
import com.rickphobia.ricknotes.core.session.SharedSessions
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.PenMode
import com.rickphobia.ricknotes.ink.SaveThread
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.panes.SideBySide
import com.rickphobia.ricknotes.panes.SideShare
import com.rickphobia.ricknotes.rest.Breaks
import com.rickphobia.ricknotes.toolbar.ToolIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File

private const val VIEW_SAVE_DELAY_MS = 300L

private val pads = SharedSessions<OpenPad>({ it.pad }, SaveThread::run)

// By name, each one width for every Document and both Panes. Touched only on the main thread.
private val sharedWidths = mutableMapOf<String, SideShare<*>>()

private fun sideShare(
    name: String,
    context: Context,
): SideShare<*> =
    sharedWidths.getOrPut(name) { SideShare(name, SharedPreferencesSettingsSource.open(context.applicationContext)) }

/** By Pane, what sends the Question its scratch panel shows. A Pane showing no Question has none. */
internal typealias ScratchSends = MutableMap<Int, (ScratchSend) -> Unit>

/** The scratch panel of [tab], as it was left. Its Sends also go straight to [receiver] when there is one. */
@Composable
internal fun rememberScratchPanel(
    tab: DocumentTab,
    receiver: ReceiverAddress?,
): ScratchPanel {
    val path = tab.pdf.path
    val pane = tab.pane
    val context = LocalContext.current.applicationContext
    return remember(path, pane, receiver) {
        val views = SharedPreferencesScratchViews.open(context)
        val state = ScratchPanelState(path, pane, pads, SaveThread, views)
        val received = ReceivedItems(receivedFolder(context).toPath(), File(path).toPath())
        val asked = AskedPanel.of(context, tab, state, receiver, received)
        val waiting = waitingOf(context, path)
        val picture = questionPictures(context, asked::find)
        val sender = QuestionSender.of(tab.pdf.treePath, receiver, waiting, tab.turns::sent, picture)
        val asks = Asks(File(path).toPath(), received.asks) { file, e -> AppLog.w("couldn't read ${file.fileName}", e) }
        val shelf = AskShelf(asks, sendThreads, picture, ::cutPicture)
        val ask = AskSender.of(tab.pdf.treePath, receiver, shelf, waiting, tab.turns::sent)
        val replies = ReplyShelfState(path, received.replies)
        val pen = PenNearby()
        val next = NextState(state, sender, nextTapsOf(path))
        val ai = AiState(state, replies, aiSource(path, received, asks), tab.turns, pen::keepsWhatShows)
        ScratchPanel(state, replies, asked, tab, Sending(sender, ask, next, waiting), BesideAi(ai, pen))
    }
}

private fun aiSource(
    path: String,
    received: ReceivedItems,
    asks: Asks,
) = AiSource(
    Lessons(File(path).toPath(), received.lessons) { file, e ->
        AppLog.w("couldn't read Lesson ${file.path.fileName}", e)
    },
    asks,
    AiItems(received.aiRecord) { AppLog.w("couldn't keep what was read", it) },
)

/** The AI panel's [state], and the [pen] on the writing side beside it. [palms] keeps palms off the row there. */
internal class BesideAi(
    val state: AiState,
    val pen: PenNearby,
    val palms: PenNearby = PenNearby(PenNearby.PUT_AWAY_MS),
)

/** Selection and scroll positions belong to this Tab. The Questions and undo histories are shared. */
internal class ScratchPanel(
    val state: ScratchPanelState,
    private val replies: ReplyShelfState,
    private val asked: AskedPanel,
    private val tab: DocumentTab,
    private val sending: Sending,
    private val ai: BesideAi,
) {
    /** Whether the Document's page is on the screen, and not only the AI panel and the scratch pad. */
    val showsPage: Boolean get() = state.showsPage

    /** Something wants to show on the Document's page. */
    fun showPage() {
        if (!showsPage) state.fold()
    }

    @Composable
    fun Buttons() {
        TextButton(onClick = state::toggleAi) { Text(stringResource(R.string.ai)) }
        TextButton(onClick = { if (state.expanded) state.fold() else state.open() }) {
            Text(stringResource(R.string.scratch))
        }
    }

    @Composable
    fun KeepOpen() {
        if (!state.wanted) return
        LaunchedEffect(state) { state.hold() }
        LaunchedEffect(state) {
            snapshotFlow(state::view).collectLatest {
                delay(VIEW_SAVE_DELAY_MS)
                state.keepView()
            }
        }
        LifecycleStartEffect(state) { onStopOrDispose { state.keepView() } }
        val pad = state.held?.pad ?: return
        // Folded too: its last ink may still wait for the save timer. Folding saves at once.
        LifecycleStartEffect(pad, state.expanded) { onStopOrDispose { state.clock.schedule(0, pad::saveNow) } }
    }

    // Tree edits consult the Document session. Keep its hold through a failed scratch save,
    // even after the last Tab goes away, so a retry never writes to a renamed Document's old path.
    fun closeWhenSaved(close: () -> Unit) = state.held?.pad?.whenSaved(close) ?: close()

    @Composable
    fun Beside(document: OpenDocument) {
        val current = state.held
        val aiOpen = state.aiOpen
        if (state.expanded || aiOpen) {
            asked.Watch(sending.waiting) { askedMs ->
                val taught = ai.state.look(askedMs)
                if (taught || askedMs != null) sending.next.taps.arrived()
                sending.waiting.look()
            }
        }
        LaunchedEffect(aiOpen, state.side) { if (aiOpen) ai.state.shown(state.side) }
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                // The same place in the layout with the AI panel on or off, so what shows isn't made anew.
                SideBySide(
                    sideShare("ai", LocalContext.current),
                    left = if (aiOpen) ({ AiSide() }) else null,
                    right = { WritingSides(document, current) },
                )
            }
            if (!state.expanded && !aiOpen && current != null) {
                TextButton(onClick = state::open) { Text(stringResource(R.string.unfold_scratch, state.selected)) }
            }
        }
    }

    @Composable
    private fun AiSide() =
        Column {
            Box(Modifier.weight(1f)) { AiPanel(ai.state, state) }
            val breaks = Breaks.of(LocalContext.current)
            val stop = remember { stopOf(tab.pdf.path) }
            val actions =
                StudyActions(
                    stop = { stop.tap { AppLog.i("trial: Stop") } },
                    undoStop = stop::undo,
                    rest = { breaks.begin(Rest(tab.pdf.treePath, tab.pdf.path, System.currentTimeMillis(), it)) },
                    back = { breaks.end() },
                )
            StudyRow(stop.isStopping, breaks.rest, ai.palms, actions)
        }

    /** The page and the scratch pad side by side, or beside the AI panel only the one picked. */
    @Composable
    private fun WritingSides(
        document: OpenDocument,
        current: OpenPad?,
    ) = Column(ai.pen.modifier.then(ai.palms.modifier)) {
        if (state.aiOpen) {
            SideSwitch(state.side, ai.state.dots) { if (it == WritingSide.PAGE) state.fold() else state.open() }
        }
        val page = @Composable {
            Column {
                Box(Modifier.weight(1f).noteUse(tab.undoSides, WritingSide.PAGE) { document.ink.revision }) {
                    document.chapters.Pages(document)
                }
                if (state.aiOpen) {
                    WritingRow(sending.waiting, ai.palms, { NextButton(sending.next, shown = null) }) {
                        AskPageButton(document, current != null, { newSinceMs }) { page ->
                            state.held?.let { sending.ask.page(it.pad, page) }
                        }
                    }
                }
            }
        }
        SideBySide(
            sideShare("scratch", LocalContext.current),
            left = page.takeIf { showsPage },
            right = if (state.expanded) ({ Panel(current, document.penMode) }) else null,
        )
    }

    /** Ink drawn after this is what an Ask is about: since the study chat last sent something, or the last Ask. */
    private val newSinceMs: Long
        get() = maxOf(ai.state.seen?.latestMs ?: 0, asked.latestMs, state.held?.pad?.lastAskMs ?: 0)

    @Composable
    private fun Panel(
        current: OpenPad?,
        penMode: () -> PenMode,
    ) = Column {
        val noteUse = Modifier.noteUse(tab.undoSides, WritingSide.SCRATCH_PAD) { state.held?.revision ?: 0 }
        Column(Modifier.weight(1f).then(noteUse)) {
            when {
                state.failed -> Text(stringResource(R.string.scratch_failed))
                current == null -> Text(stringResource(R.string.opening_document))
                else -> Questions(current, penMode)
            }
        }
        val scope = rememberCoroutineScope()
        val next = @Composable {
            NextButton(sending.next, state.selected) {
                state.pass()
                scope.launch { asked.skip() }
            }
        }
        WritingRow(sending.waiting, ai.palms, next) {
            if (current != null) {
                ScratchSendButtons(current.pad, state.selected, sending.sender)
                val isWritten = current.revision.let { !state.hasNoInk }
                AskButton(isWritten) { sending.ask.question(current.pad, state.selected) }
            }
        }
    }

    /** What the toolbar's Undo and Redo act on: [page], or the Question showing if that was used last. */
    fun shownHistory(page: DocumentInk): UndoHistory =
        tab.undoSides.history(
            buildMap {
                if (showsPage) put(WritingSide.PAGE, UndoHistory(page.canUndo, page.canRedo, page::undo, page::redo))
                state.history()?.let { put(WritingSide.SCRATCH_PAD, it) }
            },
        )

    /** Lets the number keys send the Question showing. */
    @Composable
    private fun TakeNumberKeys(pad: ScratchPad) {
        DisposableEffect(pad) {
            val send = { choice: ScratchSend -> sending.sender.send(pad, state.selected, choice) }
            tab.scratchSends[tab.pane] = send
            // Another Tab of this Pane may have taken the keys already.
            onDispose { tab.scratchSends.remove(tab.pane, send) }
        }
    }

    @Composable
    private fun Questions(
        current: OpenPad,
        penMode: () -> PenMode,
    ) {
        val pad = current.pad
        val id = state.selected
        val ids = remember(current.revision) { pad.ids }
        TakeNumberKeys(pad)
        QuestionRow(ids, state) { narrow ->
            asked.Badge(current, narrow)
            TextButton(onClick = { state.startQuestion() }) { Text(stringResource(R.string.new_question)) }
            // Beside the AI panel the switch above does this.
            if (!state.aiOpen) ToolIcon(R.drawable.ic_close, stringResource(R.string.fold_scratch), state::fold)
        }
        if (current.status.current.value == SaveStatus.FAILED) {
            Text(stringResource(R.string.not_saved), color = MaterialTheme.colorScheme.error)
        }
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).then(asked.penWatch)) {
                key(id) {
                    val shown = ShownQuestion(id, asked.head(current, id), tab.switches.zoomLocked::value)
                    QuestionPage(current, shown, state.scrolls, penMode) { step ->
                        ids.getOrNull(ids.indexOf(id) + step)?.let { state.selected = it }
                    }
                }
            }
            // The AI panel has them all.
            if (!state.aiOpen) ReplyShelf(replies, current, id)
        }
    }
}
