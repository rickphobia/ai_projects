package com.rickphobia.ricknotes.viewer

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.logging.AppLog
import kotlin.math.roundToInt

private val SIDEBAR_WIDTH = 180.dp

// Beside a Scratch pad in half a screen, the pages keep most of the room there is.
private const val MAX_SIDEBAR_SHARE = 0.4f

// A swipe this far left folds the sidebar: clearly sideways, not a scroll that drifts.
private val FOLD_SWIPE = 40.dp

/**
 * [content], the pages of the Chapter shown, with the Page sidebar to its left while that is open.
 * [pages] are the Chapter's and [position] is where they are scrolled to.
 */
@Composable
internal fun BesidePageSidebar(
    document: OpenDocument,
    pages: List<DocumentPage>,
    position: ChapterPosition,
    content: @Composable () -> Unit,
) {
    val open = document.switches.sidebarOpen
    // Kept while the sidebar is folded, so it comes back with the same headings unfolded.
    val outline = rememberOutline(document.path, wanted = open.value)
    Row(Modifier.fillMaxSize()) {
        if (open.value) {
            Column(
                Modifier
                    .sidebarWidth()
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.surface)
                    .foldOnSwipe {
                        AppLog.d("page sidebar swiped away")
                        open.value = false
                    },
            ) { SidebarTabs(document, pages, position, outline) }
            VerticalDivider()
        }
        Box(Modifier.weight(1f)) { content() }
    }
}

/** The thumbnails, and for a PDF with an [outline] a second tab with that. */
@Composable
private fun SidebarTabs(
    document: OpenDocument,
    pages: List<DocumentPage>,
    position: ChapterPosition,
    outline: OpenOutline?,
) {
    // The same way as the page counter's jump, so Chapters and the saved place follow.
    val jump = { page: PageId ->
        AppLog.i("sidebar: jumping to page ${pages.indexOfFirst { it.id == page } + 1} of ${pages.size}")
        document.chapters.jumpTo(page)
    }
    var outlinePicked by document.switches.outlinePicked
    if (outline != null) {
        SecondaryTabRow(if (outlinePicked) 1 else 0) {
            Tab(!outlinePicked, { outlinePicked = false }) { TabLabel(R.string.pages_tab) }
            Tab(outlinePicked, { outlinePicked = true }) { TabLabel(R.string.outline_tab) }
        }
        if (outlinePicked) {
            OutlineList(outline, pages, jump)
            return
        }
    }
    val shownPages by rememberUpdatedState(pages)
    val current by remember(position) {
        derivedStateOf { position.currentPage(shownPages, position.list.layoutInfo.viewportSize.height) }
    }
    val widthPx = with(LocalDensity.current) { (SIDEBAR_WIDTH - THUMBNAIL_MARGIN * 2).roundToPx() }
    val thumbnails = remember(document.pages, widthPx) { Thumbnails(document.pages, widthPx) }
    ThumbnailList(pages, current, jump) { page -> thumbnails.of(page, document.ink) }
}

// Without a Tab's usual side padding, so a label still fits on one line in half a screen.
@Composable
private fun TabLabel(
    @StringRes label: Int,
) = Text(
    stringResource(label),
    Modifier.padding(vertical = 14.dp),
    style = MaterialTheme.typography.labelLarge,
    maxLines = 1,
)

private fun Modifier.sidebarWidth(): Modifier =
    layout { measurable, constraints ->
        val width = minOf(SIDEBAR_WIDTH.roundToPx(), (constraints.maxWidth * MAX_SIDEBAR_SHARE).roundToInt())
        val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

private fun Modifier.foldOnSwipe(fold: () -> Unit): Modifier =
    pointerInput(Unit) {
        var moved = 0f
        detectHorizontalDragGestures(onDragStart = { moved = 0f }) { change, by ->
            change.consume()
            moved += by
            if (moved < -FOLD_SWIPE.toPx()) fold()
        }
    }
