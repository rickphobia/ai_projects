package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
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
import com.rickphobia.ricknotes.core.revisionlog.EntrySource
import com.rickphobia.ricknotes.core.session.ChapterIndex
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.logging.AppLog
import java.io.File

/** A one-time destination. Returning to the Tab later must restore the latest reading position. */
internal val LocalEntryPage = compositionLocalOf<MutableState<EntrySource?>?> { null }

internal class ChapterPosition(
    page: Int,
    zoom: Float,
) {
    val list = LazyListState(page)
    val view = mutableStateOf(ZoomView(zoom, panX = 0f))
}

/** One per Tab. Chapter numbers stay stable even when their first page is removed. */
internal class ChapterNavigation {
    private var selected by mutableStateOf<Int?>(null)
    private val places = mutableMapOf<Int, ChapterPosition>()
    private var requestedPage by mutableStateOf<PageId?>(null)

    fun jumpTo(page: PageId) {
        requestedPage = page
    }

    private var hiddenPosition: ReadingPosition? = null

    /** The other Pane can insert pages before a hidden Tab. Keep its Layout on the same page ID. */
    @Composable
    fun Hidden(
        tab: DocumentTab,
        ink: DocumentInk,
    ) {
        LaunchedEffect(ink) {
            val path = tab.pdf.path
            var position = tab.positions.load(path) ?: return@LaunchedEffect
            hiddenPosition = position
            selected = null
            if (ink.notebook == null) return@LaunchedEffect
            val page = ink.pages.getOrNull(position.pageIndex)?.id
            snapshotFlow { ink.pages }.collect { pages ->
                val index = pages.indexOfFirst { it.id == page }
                if (index >= 0 && index != position.pageIndex) {
                    position = position.copy(pageIndex = index)
                    hiddenPosition = position
                    tab.positions.save(path, position)
                }
            }
        }
    }

    @Composable
    fun AddButton(ink: DocumentInk) {
        if (ink.notebook == null || ink.readOnly) return
        TextButton(onClick = {
            ink.addChapter()
            val added = ink.chapters.lastIndex
            places.remove(added)
            select(ink, added)
        }) { Text(stringResource(R.string.add_chapter)) }
    }

    private fun select(
        ink: DocumentInk,
        index: Int,
    ) {
        ink.lasso.clear()
        selected = index
    }

    @Composable
    fun Pages(document: OpenDocument) {
        val ink = document.ink
        val pages by remember(ink) { derivedStateOf { documentPages(ink.pages, document.pageSizes) } }
        val chapters = ink.chapters
        val restored = rememberOpeningPosition(document, pages)
        // The Layout keeps a continuous page number, as do Export and other Document readers.
        val lookup = remember(pages, chapters) { ChapterIndex(pages.map { it.id }, chapters) }
        val starts = lookup.starts
        val initial =
            remember(ink) {
                val target = lookup.chapterFor(pages[restored.pageIndex].id) ?: 0
                // Split can reopen an existing Tab with the other Pane's page and zoom.
                if (restored != hiddenPosition) places.remove(target)
                target
            }
        val requested = requestedPage
        val destination = requested ?: document.redInk.pendingJump?.pageId
        val target = destination?.let(lookup::chapterFor)
        val index = (target ?: selected ?: initial).coerceIn(starts.indices)
        SideEffect {
            if (target != null && selected != index) ink.lasso.clear()
            selected = index
        }
        val start = starts[index]
        val end = starts.getOrNull(index + 1) ?: pages.size
        val position =
            places.getOrPut(index) {
                ChapterPosition(if (index == initial) restored.pageIndex - start else 0, restored.zoom)
            }
        LaunchedEffect(requested, lookup) {
            if (requested != null) {
                val page = pages.indexOfFirst { it.id == requested }
                if (page >= 0) position.list.scrollToItem(page - start)
                requestedPage = null
            }
        }
        Column {
            if (starts.size > 1) {
                val style = MaterialTheme.typography.headlineMedium
                Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
                    TextButton({ select(ink, index - 1) }, enabled = index > 0) { Text("‹", style = style) }
                    ChapterName(chapters[index], ink, Modifier.weight(1f, fill = false))
                    TextButton({ select(ink, index + 1) }, enabled = index < chapters.lastIndex) {
                        Text("›", style = style)
                    }
                }
            }
            key(index) { PageColumn(document, pages.subList(start, end), start, position) }
        }
    }
}

@Composable
private fun rememberOpeningPosition(
    document: OpenDocument,
    pages: List<DocumentPage>,
): ReadingPosition {
    val pending = LocalEntryPage.current
    val entry = pending?.value?.takeIf { it.documentPath == document.revisionLog.documentPath }
    if (pending != null && entry != null) SideEffect { pending.value = null }
    return remember(document.ink) {
        val saved = document.positions.load(document.path)?.fitTo(pages.size) ?: ReadingPosition(0, ZoomLimits.MIN)
        val index = entry?.let { source -> pages.indexOfFirst { it.id == source.pageId } } ?: -1
        val position = if (index >= 0) saved.copy(pageIndex = index) else saved
        AppLog.i("reopening ${File(document.path).name} at page ${position.pageIndex + 1}, zoom ${position.zoom}")
        position
    }
}
