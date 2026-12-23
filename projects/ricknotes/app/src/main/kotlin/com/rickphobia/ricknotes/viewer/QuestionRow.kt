package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R

// Below this the badge in full would leave the numbers no room.
private val NARROW = 360.dp

/**
 * The numbers of the Questions [ids], the one [panel] shows picked and in view, then the [buttons],
 * which are told when there is little room.
 */
@Composable
internal fun QuestionRow(
    ids: List<Int>,
    panel: ScratchPanelState,
    buttons: @Composable (narrow: Boolean) -> Unit,
) = BoxWithConstraints {
    val narrow = maxWidth < NARROW
    val id = panel.selected
    val list = rememberLazyListState()
    // Again when the row gets narrower, as the badge shows or the screen turns: it could hide this number.
    val width by remember { derivedStateOf { list.layoutInfo.viewportSize.width } }
    LaunchedEffect(id, width) { list.scrollToItem(ids.indexOf(id)) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), state = list) {
            items(ids) { number ->
                FilterChip(number == id, { panel.selected = number }, {
                    Text(stringResource(R.string.scratch_question, number))
                })
            }
        }
        buttons(narrow)
    }
}
