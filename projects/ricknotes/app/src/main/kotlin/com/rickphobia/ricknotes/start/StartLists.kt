package com.rickphobia.ricknotes.start

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.StartEntry

private val LOW_WINDOW = 700.dp
private val WIDE_ENOUGH = 600.dp
private val LOW_ROW = 44.dp
private val ROW = 52.dp

// Beside the title, which matters more.
private val WHY_WIDTH = 280.dp

/** Suggested and My queue. One tap on an entry picks it. */
@Composable
internal fun StartLists(
    window: StartWindow,
    modifier: Modifier,
) {
    val list = window.list
    // By the app's window and not the room left, or the rows would change under the keyboard.
    val size = LocalWindowInfo.current.containerSize
    val oneLine = with(LocalDensity.current) { size.height.toDp() < LOW_WINDOW && size.width.toDp() >= WIDE_ENOUGH }
    val tap = { action: () -> Unit -> if (window.steady.takesTaps) action() }
    val pick = { entry: StartEntry -> tap { window.choose(StartWish(entry.course, entry = entry)) } }
    LazyColumn(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        if (window.steady.shown == null) {
            if (window.isAsking) item { Small(stringResource(R.string.start_asking)) }
            return@LazyColumn
        }
        // The list stays at its first row, so suggestions that come later would be out of sight above the queue.
        item(key = "top") { Spacer(Modifier.height(1.dp)) }
        if (list.suggested.isNotEmpty()) {
            head(R.string.start_suggested)
            items(list.suggested, key = { "suggested ${it.id}" }) { EntryRow(it, oneLine, { pick(it) }) }
        }
        head(R.string.start_queue)
        if (list.queue.isEmpty()) item { Small(stringResource(R.string.start_queue_empty)) }
        items(list.queue, key = { "queue ${it.id}" }) { entry ->
            if (entry.id in window.takenOff.undoable) {
                TakenOffRow(entry, oneLine) { tap { window.takenOff.undo(entry.id) } }
            } else {
                EntryRow(entry, oneLine, { pick(entry) }) { tap { window.takenOff.takeOff(entry.id) } }
            }
        }
    }
}

private fun LazyListScope.head(words: Int) =
    item(key = words) {
        Text(
            stringResource(words),
            Modifier.padding(top = 4.dp),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge,
        )
    }

@Composable
private fun Small(words: String) = Text(words, Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall)

/** [entry], in [oneLine] or with its course and why below. [onTakeOff] is for one of the queue. */
@Composable
private fun EntryRow(
    entry: StartEntry,
    oneLine: Boolean,
    onPick: () -> Unit,
    onTakeOff: (() -> Unit)? = null,
) = Row(
    Modifier.fillMaxWidth().heightIn(min = if (oneLine) LOW_ROW else ROW).clickable(onClick = onPick),
    verticalAlignment = Alignment.CenterVertically,
) {
    val more = listOfNotNull(entry.courseName.ifEmpty { null }, entry.why).joinToString(" · ")
    if (oneLine) {
        Row(Modifier.weight(1f).padding(horizontal = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Line(entry.title, isTitle = true, Modifier.weight(1f))
            Line(more, isTitle = false, Modifier.widthIn(max = WHY_WIDTH))
        }
    } else {
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Line(entry.title, isTitle = true)
            if (more.isNotEmpty()) Line(more, isTitle = false)
        }
    }
    if (onTakeOff != null) {
        IconButton(onTakeOff) {
            val words = stringResource(R.string.start_take_off, entry.title)
            Icon(painterResource(R.drawable.ic_close), words, Modifier.size(18.dp))
        }
    }
}

@Composable
private fun Line(
    words: String,
    isTitle: Boolean,
    modifier: Modifier = Modifier,
) = Text(
    words,
    modifier,
    color = if (isTitle) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    style = if (isTitle) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodySmall,
)

/** In the place of [entry], so nothing moves while it can still come back. */
@Composable
private fun TakenOffRow(
    entry: StartEntry,
    oneLine: Boolean,
    onUndo: () -> Unit,
) = Row(
    Modifier.fillMaxWidth().heightIn(min = if (oneLine) LOW_ROW else ROW),
    verticalAlignment = Alignment.CenterVertically,
) {
    val words = "${stringResource(R.string.start_taken_off)} · ${entry.title}"
    Line(words, isTitle = false, Modifier.weight(1f).padding(horizontal = 8.dp))
    TextButton(onUndo) { Text(stringResource(R.string.start_undo)) }
}
