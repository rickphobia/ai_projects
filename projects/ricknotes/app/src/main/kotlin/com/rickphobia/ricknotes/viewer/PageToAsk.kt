package com.rickphobia.ricknotes.viewer

import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.scratch.PageAsk
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.SaveStatus
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.snip.SnipRegion
import com.rickphobia.ricknotes.snip.renderArea
import kotlinx.coroutines.runBlocking
import java.io.File

/** The [ask] about one page as it was at pen lift ([timestampMs]), [saveInk] to save first, and [draw]. */
internal class PageToAsk(
    val ask: PageAsk,
    val saveInk: () -> Boolean,
    val draw: () -> ByteArray?,
    val timestampMs: Long? = null,
)

/** Ask switch on a Question or under a page: filled and marked selected while circling is on. */
@Composable
internal fun AskButton(
    enabled: Boolean,
    active: Boolean,
    onClick: () -> Unit,
) {
    val label = stringResource(R.string.ask)
    val modifier = Modifier.semantics { selected = active }
    if (active) {
        FilledTonalButton(onClick = onClick, enabled = enabled, modifier = modifier) { Text(label) }
    } else {
        TextButton(onClick = onClick, enabled = enabled, modifier = modifier) { Text(label) }
    }
}

/** Inputs frozen at pen lift to draw a circled page Ask. */
internal class PageAskSource(
    val pages: PdfPages,
    val pdfFile: File,
    val page: DocumentPage,
    val pageNumber: Int,
    val over: OverPage,
)

/**
 * Draws with [shown], or opens a fresh instance via [openOwn] (always closed via [closeOwn]) when
 * [shown] has been closed before or during the draw. Other failures propagate unchanged.
 */
internal fun <P> drawWithOwnOnClose(
    shown: P,
    openOwn: () -> P,
    closeOwn: (P) -> Unit,
    draw: (P) -> ByteArray?,
): ByteArray? =
    try {
        draw(shown)
    } catch (_: PdfPagesClosedException) {
        val own = openOwn()
        try {
            draw(own)
        } finally {
            closeOwn(own)
        }
    }

/**
 * Freezes the page picture inputs in [source], [boxPt] and [liftedMs] at pen lift, so writing made
 * during the Undo window neither enters the request nor is blocked from saving.
 */
internal fun freezePageAsk(
    source: PageAskSource,
    boxPt: PageRect,
    liftedMs: Long,
    saveInk: () -> Boolean,
): PageToAsk {
    val page = source.page
    val width = page.size.widthPt.toFloat()
    val height = page.size.heightPt.toFloat()
    val whole = checkNotNull(SnipRegion.of(PageRect(0f, 0f, width, height), page.size))
    return PageToAsk(
        PageAsk(page.id, source.pageNumber, boxPt, width, height, circled = true),
        saveInk = saveInk,
        draw = {
            drawWithOwnOnClose(
                shown = source.pages,
                openOwn = { PdfPages(source.pdfFile) },
                closeOwn = PdfPages::close,
            ) { current ->
                runBlocking {
                    if (current !== source.pages) current.open()
                    renderArea(current, page, whole, source.over).png
                }
            }
        },
        timestampMs = liftedMs,
    )
}

/**
 * Freezes the page picture inputs, [boxPt] and [liftedMs] at pen lift, so writing made during the
 * Undo window neither enters the request nor is blocked from saving.
 */
internal fun OpenDocument.freezePageAsk(
    pageId: PageId,
    boxPt: PageRect,
    liftedMs: Long,
): PageToAsk? {
    val all = documentPages(ink.pages, pageSizes)
    val index = all.indexOfFirst { it.id == pageId }
    // Null too if another Tab just removed it.
    if (index < 0) return null
    val pdfFile = File(path)
    val session = InkSessions.session(pdfFile)
    // Without a session its last Tab has closed, and that saved everything.
    val saveInk = { session?.run { saveNow().let { status != SaveStatus.FAILED } } ?: true }
    val source = PageAskSource(pages, pdfFile, all[index], index + 1, ink.overPage(pageId))
    return freezePageAsk(source, boxPt, liftedMs, saveInk)
}
