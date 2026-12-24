package com.rickphobia.ricknotes.toolbar

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import com.rickphobia.ricknotes.ink.PenHold

/**
 * A menu over a page the pen writes on. A [DropdownMenu] is a window of its own that takes every touch on the screen
 * until it has faded out, so a stroke begun meanwhile was lost. This one goes away at once.
 */
@Composable
internal fun MenuOverPage(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!expanded) return
    DisposableEffect(Unit) { onDispose(PenHold::menuClosed) }
    DropdownMenu(expanded = true, onDismissRequest = onDismissRequest, modifier = modifier, content = content)
}
