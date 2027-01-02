package com.rickphobia.ricknotes.viewer

import android.widget.Toast
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.Asked
import com.rickphobia.ricknotes.core.scratch.Lessons
import kotlinx.coroutines.launch

/**
 * Compact "Notes" button in [QuestionRow] for a question page answering an asked question.
 * Reuses [lessons] (whose reads are cached) and never writes to synced files or ink.
 */
@Composable
internal fun NotesButton(
    current: OpenPad,
    panel: ScratchPanelState,
    document: OpenDocument,
    lessons: Lessons,
    findAsked: (Long) -> Asked?,
) {
    val questionId = panel.selected
    val askedId =
        current.revision.let {
            current.pad
                .question(questionId)
                .asked
                ?.askedId
        } ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val noNotes = stringResource(R.string.notes_none)
    val label = stringResource(R.string.notes_button)
    var busy by remember { mutableStateOf(false) }
    val lookup =
        remember(lessons, findAsked, document, context, noNotes) {
            NotesLookup(
                lessons = lessons,
                asked = findAsked,
                snapshot = document.ink::snapshot,
                jump = document.chapters::jumpTo,
                notFound = { Toast.makeText(context, noNotes, Toast.LENGTH_LONG).show() },
            )
        }
    TextButton(
        enabled = !busy,
        onClick = {
            scope.launch {
                busy = true
                try {
                    lookup.open(askedId, questionId, panel)
                } finally {
                    busy = false
                }
            }
        },
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
    ) {
        Text(label, maxLines = 1)
    }
}
