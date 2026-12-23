package com.rickphobia.ricknotes.viewer

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.scratch.PageAsk
import com.rickphobia.ricknotes.core.scratch.askBox
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.SaveStatus
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.snip.SnipRegion
import com.rickphobia.ricknotes.snip.renderArea
import kotlinx.coroutines.runBlocking
import java.io.File

/** The [ask] about one page as it was at the tap, [saveInk] to save its ink first, and [draw] for its picture. */
internal class PageToAsk(
    val ask: PageAsk,
    val saveInk: () -> Boolean,
    val draw: () -> ByteArray?,
)

/** Ask on a Question or under a page. Grey while there is nothing written to ask about. */
@Composable
internal fun AskButton(
    enabled: Boolean,
    onClick: () -> Unit,
) = TextButton(onClick, enabled = enabled) { Text(stringResource(R.string.ask)) }

/** Asks about a page of [document] in view, with [send]. New is the ink drawn after [sinceMs]. */
@Composable
internal fun AskPageButton(
    document: OpenDocument,
    isReady: Boolean,
    sinceMs: () -> Long,
    send: (PageToAsk) -> Unit,
) {
    val ink = document.ink
    val chapters = document.chapters
    // In two steps, so a scroll looks through the strokes only once another page comes into view.
    val inView by remember(chapters) { derivedStateOf { chapters.inView() } }
    val isWritten by remember(ink) { derivedStateOf { inView.any { ink.on(it).isNotEmpty() } } }
    AskButton(isReady && isWritten) { document.pageToAsk(sinceMs())?.let(send) }
}

private fun OpenDocument.pageToAsk(sinceMs: Long): PageToAsk? {
    val id = pageToAsk(chapters.inView(), sinceMs, ink::strokesOn)
    val all = documentPages(ink.pages, pageSizes)
    // Null too if another Tab just removed it.
    return all.firstOrNull { it.id == id }?.let { toAsk(it, all.indexOf(it) + 1, sinceMs) }
}

private fun OpenDocument.toAsk(
    page: DocumentPage,
    number: Int,
    sinceMs: Long,
): PageToAsk {
    val width = page.size.widthPt.toFloat()
    val height = page.size.heightPt.toFloat()
    val whole = checkNotNull(SnipRegion.of(PageRect(0f, 0f, width, height), page.size))
    val over = ink.overPage(page.id)
    val box = askBox(ink.strokesOn(page.id), sinceMs, width, height)
    val session = InkSessions.session(File(path))
    return PageToAsk(
        PageAsk(page.id, number, box, width, height),
        // Without a session its last Tab has closed, and that saved everything.
        saveInk = { session?.run { saveNow().let { status != SaveStatus.FAILED } } ?: true },
        draw = { runBlocking { renderArea(pages, page, whole, over).png } },
    )
}

private fun DocumentInk.strokesOn(page: PageId): List<Stroke> = on(page).map { it.stroke }

/**
 * The page Ask is about, of those [inView] with the current one first: the one last written on after
 * [sinceMs], or else the first with any ink. Null: none has.
 */
internal fun pageToAsk(
    inView: List<PageId>,
    sinceMs: Long,
    strokesOn: (PageId) -> List<Stroke>,
): PageId? {
    val drawn = inView.map { id -> id to strokesOn(id).maxOfOrNull { it.drawnAtMs } }.filter { it.second != null }
    val new = drawn.filter { (_, ms) -> checkNotNull(ms) > sinceMs }.maxByOrNull { (_, ms) -> checkNotNull(ms) }
    return (new ?: drawn.firstOrNull())?.first
}
