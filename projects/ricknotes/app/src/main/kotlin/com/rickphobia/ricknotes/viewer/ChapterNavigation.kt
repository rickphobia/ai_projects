package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.inkfile.Chapter
import com.rickphobia.ricknotes.core.session.ChapterIndex
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.logging.AppLog
import java.io.File

/** One per Tab: shows the open Chapter of its Document, with ‹ › to the others. */
internal class ChapterNavigation {
    private val places = ChapterPlaces()
    private var requestedPage by mutableStateOf<PageId?>(null)

    // The open Chapter's pages, and where they are scrolled to.
    private var showing by mutableStateOf<Pair<List<DocumentPage>, ChapterPosition>?>(null)

    /** The pages on the screen, the current one first. */
    fun inView(): List<PageId> {
        val (pages, position) = showing ?: return emptyList()
        return position.inView(pages).map { pages[it].id }
    }

    fun jumpTo(page: PageId) {
        requestedPage = page
    }

    /** The other Pane can insert pages before a hidden Tab. Keep its Layout on the same page ID. */
    @Composable
    fun Hidden(
        tab: DocumentTab,
        ink: DocumentInk,
        pageSizes: List<PageSize>,
    ) {
        LaunchedEffect(ink) {
            val path = tab.pdf.path
            val position = tab.positions.load(path) ?: return@LaunchedEffect
            places.hide(position, documentPages(ink.pages, pageSizes))
            if (ink.notebook == null) return@LaunchedEffect
            snapshotFlow { documentPages(ink.pages, pageSizes) to ink.chapters }.collect { (pages, chapters) ->
                places.follow(pages, chapterIndex(pages, chapters))?.let { tab.positions.save(path, it) }
            }
        }
    }

    @Composable
    fun AddButton(ink: DocumentInk) {
        if (ink.notebook == null || ink.readOnly) return
        TextButton(onClick = {
            ink.addChapter()
            select(ink, ink.chapters.lastIndex)
        }) { Text(stringResource(R.string.add_chapter)) }
    }

    private fun select(
        ink: DocumentInk,
        index: Int,
    ) {
        ink.lasso.clear()
        places.select(index)
        // The Layout is saved on this Chapter at once, so a Chapter just added must be in the Ink file too.
        ink.saveInBackground()
    }

    @Composable
    fun Pages(document: OpenDocument) {
        val ink = document.ink
        val pages by remember(ink) { derivedStateOf { documentPages(ink.pages, document.pageSizes) } }
        val chapters = ink.chapters
        // The Layout keeps a continuous page number, as do Export and other Document readers.
        val lookup = remember(pages, chapters) { chapterIndex(pages, chapters) }
        remember(ink) { places.reopen(restoredPosition(document, pages.size), pages, lookup) }
        // The same Document's Tab was moved onto this one: its page and zoom come along.
        val movedTo = document.positions.movedTo(document.path)
        // At once, from this value: the pages now showing save their old position over it as they go.
        remember(ink, movedTo) {
            movedTo?.let { places.reopen(it.fitTo(pages.size, ink.notebook != null), pages, lookup) }
        }
        val requested = requestedPage
        val destination = requested ?: document.redInk.pendingJump?.pageId
        val target = destination?.let(lookup::chapterFor)
        val shown = places.show(lookup, pages.size, target)
        SideEffect { if (places.select(shown.index) && target != null) ink.lasso.clear() }
        val start = shown.pages.first
        LaunchedEffect(requested, lookup) {
            if (requested != null) {
                val page = pages.indexOfFirst { it.id == requested }
                if (page >= 0) shown.position.goTo(page - start, requested)
                requestedPage = null
            }
        }
        // Saved in the tap, not once the Chapter is drawn: the app may be closed before that.
        val switchTo = { index: Int ->
            document.positions.save(document.path, places.positionOf(index, lookup))
            select(ink, index)
        }
        val shownPages = pages.slice(shown.pages)
        SideEffect { showing = shownPages to shown.position }
        BesidePageSidebar(document, shownPages, shown.position) {
            Column {
                if (shown.hasBar) {
                    val style = MaterialTheme.typography.headlineMedium
                    Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
                        TextButton({ switchTo(shown.index - 1) }, enabled = shown.hasPrevious) {
                            Text("‹", style = style)
                        }
                        ChapterName(chapters[shown.index], ink, Modifier.weight(1f, fill = false))
                        TextButton({ switchTo(shown.index + 1) }, enabled = shown.hasNext) { Text("›", style = style) }
                    }
                }
                key(shown.index, shown.position) { PageColumn(document, shownPages, start, shown.position) }
            }
        }
    }
}

private fun chapterIndex(
    pages: List<DocumentPage>,
    chapters: List<Chapter>,
) = ChapterIndex(pages.map { it.id }, chapters)

private fun restoredPosition(
    document: OpenDocument,
    pageCount: Int,
): ReadingPosition {
    val saved = document.positions.load(document.path) ?: ReadingPosition(0, ZoomLimits.FILL_WIDTH)
    val position = saved.fitTo(pageCount, notebook = document.ink.notebook != null)
    AppLog.i("reopening ${File(document.path).name} at page ${position.pageIndex + 1}, zoom ${position.zoom}")
    return position
}
