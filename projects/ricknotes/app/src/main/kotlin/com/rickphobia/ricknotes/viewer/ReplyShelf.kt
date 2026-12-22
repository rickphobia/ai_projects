package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.Reply

// The rest is the Question's, so there is always room to write.
private const val MAX_SHELF_SHARE = 0.45f

/**
 * The study chat's Replies to Question [id] of [current], below its page, and those whose Question is
 * gone. Nothing shows when there are none. A Reply that arrives while this shows appears by itself.
 */
@Composable
internal fun ReplyShelf(
    state: ReplyShelfState,
    current: OpenPad,
    id: Int,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { state.watch() } }
    val seen = state.seen
    if (seen.replies.isEmpty()) return
    // Read again after every edit: a first stroke or Undo can turn a blank page into a Question or back.
    val pad = current.revision.let { current.pad }
    val written = { question: Int -> pad.question(question).strokes.isNotEmpty() }
    val answers = seen.of(id, written(id))
    val loose = seen.loose(pad.ids, written)
    Column(Modifier.fillMaxWidth()) {
        if (answers.isNotEmpty()) {
            FoldingRow(state, ReplyRow.QUESTION, stringResource(R.string.replies, answers.size), answers, "$id")
        }
        if (loose.isNotEmpty()) {
            FoldingRow(state, ReplyRow.LOOSE, stringResource(R.string.loose_replies, loose.size), loose, "loose")
        }
    }
}

/** A title that folds and unfolds [replies], scrolled to the newest. [place] tells one list from the next. */
@Composable
private fun FoldingRow(
    state: ReplyShelfState,
    row: ReplyRow,
    title: String,
    replies: List<Reply>,
    place: String,
) {
    val open = state.open == row
    HorizontalDivider()
    Text(
        (if (open) "▾ " else "▸ ") + title,
        Modifier.fillMaxWidth().clickable { state.toggle(row) }.padding(horizontal = 16.dp, vertical = 12.dp),
        style = MaterialTheme.typography.labelLarge,
    )
    if (!open) return
    key(place) {
        val list = rememberLazyListState(replies.lastIndex)
        LaunchedEffect(replies.size) { list.scrollToItem(replies.lastIndex) }
        LazyColumn(Modifier.fillMaxWidth().atMostShelfHigh().mouseWheel(list), list) {
            items(replies, key = { "${it.questionId}-${it.number}" }) { ReplyItem(it) }
        }
    }
}

// Column measures this before the page above it, which then takes what is left.
private fun Modifier.atMostShelfHigh(): Modifier =
    layout { measurable, constraints ->
        val height = (constraints.maxHeight * MAX_SHELF_SHARE).toInt()
        val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = height))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
