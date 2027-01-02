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
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.scratch.Asked
import com.rickphobia.ricknotes.core.scratch.Lessons
import com.rickphobia.ricknotes.core.scratch.notesPage
import com.rickphobia.ricknotes.core.session.DocumentSnapshot
import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Looks up the notes page written during an asked question's lesson off the main thread, folds the
 * scratch side if the AI panel is on, and jumps to the page.
 */
internal class NotesLookup(
    private val lessons: Lessons,
    private val asked: (Long) -> Asked?,
    private val snapshot: () -> DocumentSnapshot,
    private val jump: (PageId) -> Unit,
    private val notFound: () -> Unit,
    private val log: (String, Throwable?) -> Unit = { text, e ->
        if (e == null) AppLog.i(text) else AppLog.w(text, e)
    },
) {
    /** Finds and opens the notes page for [askedId] on Q[questionId], or calls [notFound] on none or IO failure. */
    suspend fun open(
        askedId: Long,
        questionId: Int,
        panel: ScratchPanelState,
    ) {
        val result =
            try {
                withContext(Dispatchers.IO) {
                    val question = asked(askedId)
                    if (question == null) {
                        null
                    } else {
                        val allLessons = lessons.look()
                        val doc = snapshot()
                        val order = doc.pages.map { it.id }
                        notesPage(question, allLessons, doc.strokes, order)?.let { it to order }
                    }
                }
            } catch (e: IOException) {
                log("Notes: couldn't look up notes page for Q$questionId", e)
                null
            }
        if (result == null) {
            notFound()
            return
        }
        val (page, order) = result
        log("Notes: jumping to page ${order.indexOf(page) + 1} of ${order.size}", null)
        if (panel.aiOpen) panel.fold()
        jump(page)
    }
}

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
