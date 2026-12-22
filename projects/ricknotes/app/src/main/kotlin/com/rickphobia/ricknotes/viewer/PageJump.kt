package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.logging.AppLog

/**
 * "12 / 100" over [pages], those of the Chapter shown. Tapping it asks for one of them by the same
 * count, and [onJump] goes there.
 */
@Composable
internal fun PageNavigator(
    pageIndex: Int,
    pages: List<DocumentPage>,
    onJump: (PageId) -> Unit,
    modifier: Modifier = Modifier,
) {
    var asking by remember { mutableStateOf(false) }
    PageIndicator(pageIndex, pages.size, onClick = { asking = true }, modifier = modifier)
    if (asking) {
        JumpToPageDialog(
            pages = pages,
            onJump = { page ->
                asking = false
                AppLog.i("jumping to page ${pages.indexOfFirst { it.id == page } + 1} of ${pages.size}")
                onJump(page)
            },
            onDismiss = { asking = false },
        )
    }
}

@Composable
private fun PageIndicator(
    pageIndex: Int,
    pageCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = INDICATOR_ALPHA),
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
    ) {
        Text(
            text = stringResource(R.string.page_indicator, pageIndex + 1, pageCount),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

/** Asks for a page number; [onJump] gets the page's ID, and only one of [pages] can be chosen. */
@Composable
private fun JumpToPageDialog(
    pages: List<DocumentPage>,
    onJump: (PageId) -> Unit,
    onDismiss: () -> Unit,
) {
    var typed by remember { mutableStateOf("") }
    val target = pageFromNumber(typed, pages)
    val jump = { target?.let(onJump) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.go_to_page)) },
        text = {
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it },
                label = { Text(stringResource(R.string.page_number_range, pages.size)) },
                singleLine = true,
                isError = typed.isNotBlank() && target == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { jump() }),
            )
        },
        confirmButton = {
            TextButton(onClick = { jump() }, enabled = target != null) { Text(stringResource(R.string.go)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private const val INDICATOR_ALPHA = 0.8f
