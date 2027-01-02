package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.scratch.Asked
import com.rickphobia.ricknotes.core.scratch.Lessons
import com.rickphobia.ricknotes.core.scratch.notesPage
import com.rickphobia.ricknotes.core.session.DocumentSnapshot
import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.Dispatchers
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
