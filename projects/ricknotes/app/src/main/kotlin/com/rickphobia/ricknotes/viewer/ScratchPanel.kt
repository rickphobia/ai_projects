package com.rickphobia.ricknotes.viewer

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleStartEffect
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.SaveStatus
import com.rickphobia.ricknotes.core.session.SharedSessions
import com.rickphobia.ricknotes.ink.PenMode
import com.rickphobia.ricknotes.ink.SaveStatusState
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.toolbar.ToolIcon
import com.rickphobia.ricknotes.toolbar.UndoRedoButtons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import java.io.File
import java.nio.file.Path

internal class OpenPad(
    path: Path,
    val clock: Clock,
) {
    val status = SaveStatusState("${path.fileName}.scratch")
    val pad = ScratchPad.open(path, clock, status)
    var revision by mutableIntStateOf(0)
}

/** Selection and scroll positions belong to this Tab. The Questions and undo histories are shared. */
internal class ScratchPanel(
    private val pads: SharedSessions<OpenPad>,
    private val clock: Clock,
) {
    private var expanded by mutableStateOf(false)
    private var held by mutableStateOf<OpenPad?>(null)
    private var failed by mutableStateOf(false)
    private var selected by mutableIntStateOf(0)
    private val offsets = mutableMapOf<Int, Float>()

    @Composable
    fun Button() {
        TextButton(onClick = { expanded = !expanded }) { Text(stringResource(R.string.scratch)) }
    }

    @Composable
    fun KeepOpen(path: String) {
        if (!expanded && held == null) return
        LaunchedEffect(path) { load(File(path).toPath()) }
        val pad = held?.pad ?: return
        if (expanded) LifecycleStartEffect(pad) { onStopOrDispose { clock.schedule(0, pad::saveNow) } }
    }

    // Tree edits consult the Document session. Keep its hold through a failed scratch save,
    // even after the last Tab goes away, so a retry never writes to a renamed Document's old path.
    fun closeWhenSaved(close: () -> Unit) = held?.pad?.whenSaved(close) ?: close()

    @Suppress("TooGenericExceptionCaught") // A damaged Question or storage failure must leave the Document usable.
    private suspend fun load(path: Path) {
        failed = false

        fun close() = pads.close(path) { AppLog.i("closed scratch pad for ${path.fileName}, saved=$it") }
        try {
            openOrClose(Dispatchers.IO, { pads.open(path) { OpenPad(path, clock) } }, { held = it }, { close() })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e("couldn't open scratch pad for ${path.fileName}", e)
            failed = true
            return
        }
        try {
            val pad = checkNotNull(held).pad
            selected = pad.ids.lastOrNull() ?: pad.newQuestion()
            AppLog.i("opened scratch pad for ${path.fileName}, ${pad.ids.size} Questions")
            awaitCancellation()
        } finally {
            close()
        }
    }

    @Composable
    fun Modifier.documentKeys(): Modifier {
        val current = held
        val context = LocalContext.current.applicationContext
        return scratchKeys(expanded && current != null) { choice ->
            current?.let { sendQuestion(context, it.pad, selected, choice) }
        }
    }

    @Composable
    fun Beside(document: OpenDocument) {
        val current = held
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { document.chapters.Pages(document) }
            if (expanded) {
                Column(Modifier.weight(1f)) {
                    when {
                        failed -> Text(stringResource(R.string.scratch_failed))
                        current == null -> Text(stringResource(R.string.opening_document))
                        else -> Questions(current, document.penMode)
                    }
                }
            } else if (current != null) {
                TextButton(onClick = { expanded = true }) { Text("‹ Q$selected") }
            }
        }
    }

    @Composable
    private fun Questions(
        current: OpenPad,
        penMode: () -> PenMode,
    ) {
        val pad = current.pad
        val id = selected
        val ids = remember(current.revision) { pad.ids }
        val list = rememberLazyListState()
        LaunchedEffect(id) { list.scrollToItem(ids.indexOf(id)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            LazyRow(Modifier.weight(1f), state = list) {
                items(ids) { number -> FilterChip(number == id, { selected = number }, { Text("Q$number") }) }
            }
            TextButton(onClick = {
                selected = pad.newQuestion()
                current.revision++
            }) { Text("+") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            val history = pad.historyState(id)
            UndoRedoButtons(history.canUndo, history.canRedo, {
                pad.undo(id)
                current.revision++
            }, {
                pad.redo(id)
                current.revision++
            })
            ScratchSendButtons(pad, id)
            ToolIcon(R.drawable.ic_close, stringResource(R.string.fold_scratch), { expanded = false })
        }
        if (current.status.current.value == SaveStatus.FAILED) {
            Text(stringResource(R.string.not_saved), color = MaterialTheme.colorScheme.error)
        }
        key(id) {
            QuestionPage(current, id, offsets, penMode) { step ->
                ids.getOrNull(ids.indexOf(id) + step)?.let { selected = it }
            }
        }
    }
}
