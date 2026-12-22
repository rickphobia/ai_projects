package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.outline.OutlineHeading
import com.rickphobia.ricknotes.core.outline.OutlineRow
import com.rickphobia.ricknotes.core.outline.outlineRows
import com.rickphobia.ricknotes.core.outline.unfoldedAtFirst
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private val ROW_HEIGHT = 40.dp
private val FOLD_BUTTON = 32.dp
private val INDENT = 10.dp
private const val MAX_TITLE_LINES = 3
private const val UNFOLDED_DEGREES = 90f

/** A PDF's Outline, and which of its headings are unfolded. */
internal class OpenOutline(
    private val headings: List<OutlineHeading>,
) {
    private var unfolded by mutableStateOf(unfoldedAtFirst(headings))

    val rows: List<OutlineRow> get() = outlineRows(headings, unfolded)

    fun toggle(heading: OutlineHeading) {
        unfolded = if (heading in unfolded) unfolded - heading else unfolded + heading
    }
}

/** The Outline of the PDF at [path], read once [wanted] so opening the PDF never waits for it; null without one. */
@Composable
internal fun rememberOutline(
    path: String,
    wanted: Boolean,
): OpenOutline? {
    val outline by produceState<OpenOutline?>(null, path, wanted) {
        if (wanted && value == null) {
            val headings = withContext(Dispatchers.IO) { readOutline(File(path)) }
            value = OpenOutline(headings).takeIf { headings.isNotEmpty() }
        }
    }
    return outline
}

/** The headings of [outline] with their page in [pages]; a tap gives that page to [onPick], the arrow folds. */
@Composable
internal fun OutlineList(
    outline: OpenOutline,
    pages: List<DocumentPage>,
    onPick: (PageId) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(outline.rows) { row ->
            HeadingRow(row, row.heading.indexIn(pages), { onPick(pages[it].id) }) { outline.toggle(row.heading) }
        }
    }
}

@Composable
private fun HeadingRow(
    row: OutlineRow,
    pageIndex: Int?,
    onPick: (Int) -> Unit,
    onFold: () -> Unit,
) {
    // A heading that leads nowhere still folds.
    val tap = pageIndex?.let { { onPick(it) } } ?: onFold.takeIf { row.folds }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = tap != null) { tap?.invoke() }
            .heightIn(min = ROW_HEIGHT)
            .padding(start = INDENT * row.depth, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (row.folds) FoldButton(row, onFold) else Spacer(Modifier.width(FOLD_BUTTON))
        Text(
            row.heading.title,
            Modifier.weight(1f).padding(vertical = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            maxLines = MAX_TITLE_LINES,
            overflow = TextOverflow.Ellipsis,
        )
        pageIndex?.let {
            Text(
                (it + 1).toString(),
                Modifier.padding(start = 4.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
private fun FoldButton(
    row: OutlineRow,
    onFold: () -> Unit,
) {
    val label = if (row.unfolded) R.string.fold_heading else R.string.unfold_heading
    IconButton(onFold, Modifier.size(FOLD_BUTTON)) {
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = stringResource(label, row.heading.title),
            modifier = Modifier.rotate(if (row.unfolded) UNFOLDED_DEGREES else 0f),
        )
    }
}
