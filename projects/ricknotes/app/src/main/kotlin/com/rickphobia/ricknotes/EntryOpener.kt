package com.rickphobia.ricknotes

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.layout.TabPosition
import com.rickphobia.ricknotes.core.revisionlog.Entry
import com.rickphobia.ricknotes.core.revisionlog.EntrySource
import com.rickphobia.ricknotes.core.session.DocumentSession
import com.rickphobia.ricknotes.files.PdfEntry
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.panes.pdfAt
import com.rickphobia.ricknotes.panes.startPosition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * "Open in Document" on the Revision log screen [route]: opens an Entry's Document at the Entry's
 * page, then leaves the screen with [go]. [pageIndex] finds the page in the PDF's ink. One per visit
 * to the screen: it opens one Entry, so a double tap does nothing more.
 */
internal class EntryOpener(
    private val storage: AppStorage<*>,
    private val route: Screen.RevisionLog,
    private val scope: CoroutineScope,
    private val go: (Screen) -> Unit,
    private val pageIndex: (File, PageId) -> Int? = ::pageIndexNow,
    private val log: (String, Throwable?) -> Unit = AppLog::w,
) {
    // Never set back: [go] leaves the screen.
    private var opening = false

    fun open(
        pdf: PdfEntry,
        source: EntrySource,
    ) {
        if (opening) return
        opening = true
        scope.launch {
            // Resolve before laying out either Pane. Both can show this PDF at different positions.
            val page = withContext(Dispatchers.IO) { savedPage(File(pdf.path), source) } ?: (source.pageNumber - 1)
            // At the Entry's page even when the Tab is already open, keeping the zoom it was last read at.
            val zoom = startPosition(storage.readingPositions, pdf).zoom
            storage.layout.change { openAt(pdf.treePath, TabPosition(page, zoom)) }
            go(Screen.Document(route.studyFolder, backTo = route))
        }
    }

    // The ink only makes the page more exact, so nothing wrong with it may stop the Document opening.
    @Suppress("TooGenericExceptionCaught")
    private fun savedPage(
        pdf: File,
        source: EntrySource,
    ): Int? =
        try {
            pageIndex(pdf, source.pageId)
        } catch (e: Exception) {
            log("Open in Document: using the recorded page for ${pdf.name}", e)
            null
        }
}

/** The index of [page] in the ink of [pdf], open in a Tab or as saved; null if it isn't there. */
private fun pageIndexNow(
    pdf: File,
    page: PageId,
): Int? {
    val session = InkSessions.session(pdf) ?: return DocumentSession.savedPageIndex(pdf.toPath(), page)
    return session.pages.indexOfFirst { it.id == page }.takeIf { it >= 0 }
}

/** [entry]'s Document, or null when it has been renamed or moved. */
internal fun entryDocument(
    entry: Entry,
    studyFolder: String,
): PdfEntry? {
    val pdf = pdfAt(studyFolder, entry.source.documentPath)
    if (File(pdf.path).isFile) return pdf
    AppLog.w("Open in Document: ${pdf.name} not found")
    return null
}
