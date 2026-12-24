package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.inkfile.Chapter
import com.rickphobia.ricknotes.ink.DocumentInk

@Composable
internal fun ChapterName(
    chapter: Chapter,
    ink: DocumentInk,
    canRename: Boolean,
    modifier: Modifier,
) {
    var editing by remember(chapter, canRename) { mutableStateOf(false) }
    Text(
        chapter.name,
        modifier =
            modifier
                .combinedClickable(enabled = canRename, onClick = {}, onLongClick = { editing = true })
                // As high as the bar, so a finger needn't hit the letters.
                .fillMaxHeight()
                .wrapContentHeight(),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    if (!editing) return
    val focus = remember { FocusRequester() }
    var name by remember { mutableStateOf(TextFieldValue(chapter.name, TextRange(0, chapter.name.length))) }
    AlertDialog(
        onDismissRequest = { editing = false },
        title = { Text(stringResource(R.string.rename_title, chapter.name)) },
        text = {
            OutlinedTextField(name, { name = it }, Modifier.focusRequester(focus), singleLine = true)
            LaunchedEffect(focus) { focus.requestFocus() }
        },
        confirmButton = {
            TextButton(
                enabled = name.text.isNotBlank(),
                onClick = {
                    ink.renameChapter(chapter.firstPage, name.text)
                    editing = false
                },
            ) { Text(stringResource(R.string.rename)) }
        },
        dismissButton = { TextButton(onClick = { editing = false }) { Text(stringResource(R.string.cancel)) } },
    )
}
