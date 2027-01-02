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
import com.rickphobia.ricknotes.adapters.settings.SharedPreferencesSettingsSource
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.scratch.Question
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.scratch.WritingSide
import com.rickphobia.ricknotes.core.session.SaveStatus
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.panes.SideBySide
import com.rickphobia.ricknotes.panes.SideShare
import com.rickphobia.ricknotes.toolbar.ToolIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private const val VIEW_SAVE_DELAY_MS = 300L

// By name, each one width for every Document and both Panes. Touched only on the main thread.
private val sharedWidths = mutableMapOf<String, SideShare<*>>()

private fun sideShare(
    name: String,
    context: Context,
): SideShare<*> =
    sharedWidths.getOrPut(name) { SideShare(name, SharedPreferencesSettingsSource.open(context.applicationContext)) }

/** By Pane, what sends the Question its scratch panel shows. A Pane showing no Question has none. */
internal typealias ScratchSends = MutableMap<Int, (ScratchSend) -> Unit>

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

    val circleAsk: CircleAsk get() = sending.circleAsk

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
        LifecycleStartEffect(sending.study) {
            // Ask first so a pending circle sends before a pending Stop, and circling turns off with this Pane.
            onStopOrDispose { sending.onStopOrDispose() }
        }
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
        // Hidden Tabs keep DocumentScreen and its panel alive; drop any pending AI open when Beside leaves.
        DisposableEffect(state) { onDispose { state.pendingAiOpen.cancel() } }
        val current = state.held
        val aiOpen = state.aiOpen
        if (state.expanded || aiOpen) {
            asked.Watch(sending.waiting) { askedMs ->
                state.pendingAiOpen.openIfReady(ai.pen.keepsWhatShows())
                val taught = ai.state.look(askedMs)
                if (taught || askedMs != null) sending.next.taps.arrived()
                sending.waiting.look()
            }
        }
        LaunchedEffect(aiOpen, state.side) { if (aiOpen) ai.state.shown(state.side) }
        val circleEnv =
            remember(sending, state) {
                AiCircleEnv(
                    sending.circleAsk,
                    sending.study.hasReceiver,
                    { state.held?.pad },
                    sending.ask::item,
                    sending.study.tell,
                )
            }
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                // The same place in the layout with the AI panel on or off, so what shows isn't made anew.
                SideBySide(
                    sideShare("ai", LocalContext.current),
                    left = if (aiOpen) ({ AiWithStudyRow(ai, state, sending.study, circleEnv, asked.seen) }) else null,
                    right = { WritingSides(document, current) },
                )
            }
            if (!state.expanded && !aiOpen && current != null) {
                TextButton(onClick = state::open) { Text(stringResource(R.string.unfold_scratch, state.selected)) }
            }
        }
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
        val pageAsk =
            AskCircling<PageId>(sending.circleAsk, enabled = { state.held != null }) { pageId, boxPt, liftedMs ->
                val pad = state.held?.pad
                val frozen = document.freezePageAsk(pageId, boxPt, liftedMs)
                if (pad == null || frozen == null) {
                    null
                } else {
                    if (state.aiOpen) state.pendingAiOpen.disarm() else state.pendingAiOpen.arm()
                    val send: () -> Unit = {
                        sending.ask.page(pad, frozen)
                        state.pendingAiOpen.request(ai.pen.keepsWhatShows())
                    }
                    send
                }
            }
        val pageDoc = document.copy(ask = pageAsk)
        val page = @Composable {
            Column {
                Box(Modifier.weight(1f).noteUse(tab.undoSides, WritingSide.PAGE) { document.ink.revision }) {
                    document.chapters.Pages(pageDoc)
                }
                if (state.aiOpen) {
                    WritingRow(
                        sending.waiting,
                        ai.palms,
                        { NextButton(sending.next, shown = null) },
                        sending.circleAsk,
                    ) {
                        AskButton(current != null, sending.circleAsk.isActive, sending.circleAsk::toggle)
                    }
                }
            }
        }
        SideBySide(
            sideShare("scratch", LocalContext.current),
            left = page.takeIf { showsPage },
            right = if (state.expanded) ({ Panel(document, current) }) else null,
        )
    }

    @Composable
    private fun Panel(
        document: OpenDocument,
        current: OpenPad?,
    ) = Column {
        val noteUse = Modifier.noteUse(tab.undoSides, WritingSide.SCRATCH_PAD) { state.held?.revision ?: 0 }
        Column(Modifier.weight(1f).then(noteUse)) {
            when {
                state.failed -> Text(stringResource(R.string.scratch_failed))
                current == null -> Text(stringResource(R.string.opening_document))
                else -> Questions(document, current)
            }
        }
        val scope = rememberCoroutineScope()
        val next = @Composable {
            NextButton(sending.next, state.selected) {
                state.pass()
                scope.launch { asked.skip() }
            }
        }
        WritingRow(sending.waiting, ai.palms, next, sending.circleAsk) {
            if (current != null) {
                ScratchSendButtons(current.pad, state.selected, sending.sender)
                AskButton(true, sending.circleAsk.isActive, sending.circleAsk::toggle)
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
        document: OpenDocument,
        current: OpenPad,
    ) {
        val pad = current.pad
        val id = state.selected
        val ids = remember(current.revision) { pad.ids }
        TakeNumberKeys(pad)
        QuestionRow(ids, state) { narrow ->
            asked.Badge(current, narrow)
            NotesButton(current, state, document, ai.state.lessons, asked::find)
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
                    val pasted = { document.onPaste(WritingSide.SCRATCH_PAD) }
                    val questionAsk =
                        AskCircling<Question>(
                            sending.circleAsk,
                            enabled = { state.held != null },
                        ) { frozen, boxPt, liftedMs ->
                            { sending.ask.question(current.pad, frozen, boxPt, liftedMs) }
                        }
                    val shown =
                        ShownQuestion(
                            id,
                            asked.head(current, id),
                            tab.switches.zoomLocked::value,
                            pasted,
                            document.fingerGestures,
                            questionAsk,
                        )
                    QuestionPage(current, shown, state.scrolls, document.penMode) { step ->
                        ids.getOrNull(ids.indexOf(id) + step)?.let { state.selected = it }
                    }
                }
            }
            // The AI panel has them all.
            if (!state.aiOpen) ReplyShelf(replies, current, id)
        }
    }
}
