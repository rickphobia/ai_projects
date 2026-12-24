package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R

// As low as a finger still hits, since it takes its height from the page.
private val BAR_HEIGHT = 48.dp
private val ARROW_WIDTH = 48.dp

// Narrower than this, as in half an upright tablet beside the AI panel, + Chapter is only a +.
private val ROOM_FOR_WORDS = 320.dp

/**
 * One row above the pages: ‹, the [name], ›, and + Chapter if there is an [add]. A long name is cut,
 * never a button. A palm resting on it while the [pen] writes below presses nothing.
 */
@Composable
internal fun ChapterBar(
    shown: ShownChapter,
    pen: PenNearby,
    switchTo: (Int) -> Unit,
    add: (() -> Unit)?,
    name: @Composable (Modifier) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxWidth().height(BAR_HEIGHT).palmsOff(pen)) {
    val words = maxWidth >= ROOM_FOR_WORDS
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), Arrangement.Center, Alignment.CenterVertically) {
            Arrow("‹", shown.hasPrevious) { switchTo(shown.index - 1) }
            name(Modifier.weight(1f, fill = false))
            Arrow("›", shown.hasNext) { switchTo(shown.index + 1) }
        }
        add?.let { AddButton(words, it) }
    }
}

@Composable
private fun Arrow(
    sign: String,
    enabled: Boolean,
    onClick: () -> Unit,
) = TextButton(
    onClick,
    Modifier.width(ARROW_WIDTH).fillMaxHeight(),
    enabled,
    contentPadding = PaddingValues(0.dp),
) { Text(sign, style = MaterialTheme.typography.headlineMedium) }

@Composable
private fun AddButton(
    words: Boolean,
    onClick: () -> Unit,
) {
    val label = stringResource(R.string.add_chapter)
    if (words) {
        TextButton(onClick) { Text(label, maxLines = 1) }
    } else {
        TextButton(
            onClick,
            Modifier.width(ARROW_WIDTH).fillMaxHeight().semantics { contentDescription = label },
            contentPadding = PaddingValues(0.dp),
        ) { Text("+", style = MaterialTheme.typography.headlineMedium) }
    }
}
