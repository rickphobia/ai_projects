package com.rickphobia.ricknotes.viewer

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleStartEffect
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.adapters.settings.SharedPreferencesScratchViews
import com.rickphobia.ricknotes.adapters.settings.SharedPreferencesSettingsSource
import com.rickphobia.ricknotes.core.scratch.ReceivedItems
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.session.SaveStatus
import com.rickphobia.ricknotes.core.session.SharedSessions
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.PenMode
import com.rickphobia.ricknotes.ink.SaveThread
import com.rickphobia.ricknotes.panes.SideBySide
import com.rickphobia.ricknotes.panes.SideShare
import com.rickphobia.ricknotes.toolbar.ToolIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import java.io.File

private const val VIEW_SAVE_DELAY_MS = 300L

private val pads = SharedSessions<OpenPad>({ it.pad }, SaveThread::run)

// One width for every Document and both Panes. Made on the main thread, at the first panel.
private var sharedWidth: SideShare<*>? = null

private fun sideShare(context: Context): SideShare<*> =
    sharedWidth ?: SideShare("scratch", SharedPreferencesSettingsSource.open(context.applicationContext))
        .also { sharedWidth = it }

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
        val sender = QuestionSender.of(context, tab.pdf.treePath, receiver, asked::find)
        ScratchPanel(state, ReplyShelfState(path, received.replies), asked, tab, sender)
    }
}

/** Selection and scroll positions belong to this Tab. The Questions and undo histories are shared. */
internal class ScratchPanel(
    private val state: ScratchPanelState,
    private val replies: ReplyShelfState,
    private val asked: AskedPanel,
    private val tab: DocumentTab,
    private val sender: QuestionSender,
) {
    @Composable
    fun Button() {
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
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                SideBySide(
                    sideShare(LocalContext.current),
                    left = {
                        Box(Modifier.noteUse(tab.undoSides, WritingSide.PAGE) { document.ink.revision }) {
                            document.chapters.Pages(document)
                        }
                    },
                    right = if (state.expanded) ({ Panel(current, document.penMode) }) else null,
                )
            }
            if (!state.expanded && current != null) {
                TextButton(onClick = state::open) { Text(stringResource(R.string.unfold_scratch, state.selected)) }
            }
        }
    }

    @Composable
    private fun Panel(
        current: OpenPad?,
        penMode: () -> PenMode,
    ) = Column(Modifier.noteUse(tab.undoSides, WritingSide.SCRATCH_PAD) { state.held?.revision ?: 0 }) {
        when {
            state.failed -> Text(stringResource(R.string.scratch_failed))
            current == null -> Text(stringResource(R.string.opening_document))
            else -> Questions(current, penMode)
        }
    }

    /** What the toolbar's Undo and Redo act on: [page], or the Question showing if that was used last. */
    fun shownHistory(page: DocumentInk): UndoHistory =
        tab.undoSides.history(
            buildMap {
                put(WritingSide.PAGE, UndoHistory(page.canUndo, page.canRedo, page::undo, page::redo))
                state.history()?.let { put(WritingSide.SCRATCH_PAD, it) }
            },
        )

    /** Lets the number keys send the Question showing. */
    @Composable
    private fun TakeNumberKeys(pad: ScratchPad) {
        DisposableEffect(pad) {
            val send = { choice: ScratchSend -> sender.send(pad, state.selected, choice) }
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
        val list = rememberLazyListState()
        TakeNumberKeys(pad)
        asked.Watch()
        // Again when the row gets narrower, as the badge shows or the screen turns: it could hide this number.
        val width by remember { derivedStateOf { list.layoutInfo.viewportSize.width } }
        LaunchedEffect(id, width) { list.scrollToItem(ids.indexOf(id)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            LazyRow(Modifier.weight(1f), state = list) {
                items(ids) { number ->
                    FilterChip(number == id, { state.selected = number }, {
                        Text(stringResource(R.string.scratch_question, number))
                    })
                }
            }
            asked.Badge(current)
            TextButton(onClick = state::startQuestion) { Text(stringResource(R.string.new_question)) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            ScratchSendButtons(pad, id, sender)
            ToolIcon(R.drawable.ic_close, stringResource(R.string.fold_scratch), state::fold)
        }
        if (current.status.current.value == SaveStatus.FAILED) {
            Text(stringResource(R.string.not_saved), color = MaterialTheme.colorScheme.error)
        }
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).then(asked.penWatch)) {
                key(id) {
                    QuestionPage(current, ShownQuestion(id, asked.head(current, id)), state.scrolls, penMode) { step ->
                        ids.getOrNull(ids.indexOf(id) + step)?.let { state.selected = it }
                    }
                }
            }
            ReplyShelf(replies, current, id)
        }
    }
}
