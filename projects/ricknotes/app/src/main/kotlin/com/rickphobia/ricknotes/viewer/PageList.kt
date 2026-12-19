package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.redink.RedMark
import com.rickphobia.ricknotes.core.revisionlog.EntryKind
import com.rickphobia.ricknotes.core.touch.FingerGestures
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.InkLayer
import com.rickphobia.ricknotes.ink.LassoAction
import com.rickphobia.ricknotes.ink.LassoMenu
import com.rickphobia.ricknotes.ink.PageInk
import com.rickphobia.ricknotes.ink.PenMode
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.revisionlog.RevisionLogAdder
import com.rickphobia.ricknotes.revisionlog.RevisionLogNoteBar
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import java.io.File
import kotlin.math.roundToInt

private val PAGE_GAP = 8.dp

// How long the view must be still before zoomed pages are drawn sharp again: long enough to skip
// the frames of a pinch or fling, short enough that the student doesn't wait.
private const val SETTLE_MS = 250L

// The reading position is saved this long after it stops changing, and again on leaving.
private const val SAVE_DELAY_MS = 500L

// A sharp part reaches this share of the screen past each edge, so small scrolls stay sharp.
private const val SHARP_MARGIN_SHARE = 8

// A Red mark jumped to sits a quarter of the screen down, with the question above it in view.
private const val SCREEN_ABOVE_RED_MARK_SHARE = 4f

/** Where the pages of one Document are being looked at from: what [PageList] needs from its screen. */
internal data class OpenDocument(
    val pages: PdfPages,
    val pageSizes: List<PageSize>,
    val path: String,
    val positions: ReadingPositions,
    val ink: DocumentInk,
    val fingerGestures: FingerGestures,
    val revisionLog: RevisionLogAdder,
    val openDropped: (File) -> Unit,
    val sharedImage: SharedImagePlacement?,
    val redInk: RedInk,
    val penMode: () -> PenMode,
) {
    /** A PDF dropped onto a page is copied into this Document's folder. */
    val pdfDropTarget: PdfDropTarget
        get() = PdfDropTarget(checkNotNull(File(path).parentFile), openDropped)
}

/**
 * A zoomable column of pages with ink on top. Saves and restores the reading position.
 */
@Composable
internal fun PageList(document: OpenDocument) {
    val ink = document.ink
    val pagesState = remember(ink) { derivedStateOf { documentPages(ink.pages, document.pageSizes) } }
    val restored = remember(document.path) { restoredPosition(document, pagesState.value.size) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = restored.pageIndex)
    val view = remember { mutableStateOf(ZoomView(restored.zoom, panX = 0f)) }
    var settled by remember { mutableStateOf<SettledView?>(null) }
    val strokeRenderer = remember { CanvasStrokeRenderer.create() }

    val background = MaterialTheme.colorScheme.surfaceVariant
    val viewport = Modifier.fillMaxSize().background(background).clipToBounds()
    BoxWithConstraints(modifier = viewport.mouseWheel(listState::dispatchRawDelta)) {
        val screen = ViewportSize(constraints.maxWidth, constraints.maxHeight)
        val gapPx = with(LocalDensity.current) { PAGE_GAP.roundToPx() }
        val pageWidthPx = zoomedListWidth(screen, view.value) - gapPx * 2
        val pageLayout = { page: DocumentPage, number: Int ->
            PageLayout(checkNotNull(page.pdfIndex), number, page.size, screen.width - gapPx * 2, sharpMargin(screen))
        }
        val current by remember(screen) {
            derivedStateOf {
                currentPage(visiblePages(listState.layoutInfo), screen.height) ?: listState.firstVisibleItemIndex
            }
        }
        LaunchedEffect(listState, screen, gapPx) {
            // Opening the Scratch pad can halve the viewport while the pan is still in old pixels.
            view.value = view.value.panBy(0f, screen.width.toFloat())
            snapshotFlow { listState.layoutInfo to view.value }.collectLatest { (info, stillView) ->
                delay(SETTLE_MS)
                settled = settle(info, stillView, screen, gapPx)
            }
        }
        SavePosition(document) { ReadingPosition(current, view.value.zoom) }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(PAGE_GAP),
            verticalArrangement = Arrangement.spacedBy(PAGE_GAP),
            // Every touch goes to the ink layer on top, which moves the list itself.
            userScrollEnabled = false,
            modifier = Modifier.zoomedLayout(view, screen),
        ) {
            // Keyed by page ID, so a page keeps its drawn image when one is inserted above it.
            itemsIndexed(pagesState.value, key = { _, page -> page.id.value }) { index, page ->
                val overlay = @Composable { PageOverlay(ink, document.redInk, page, strokeRenderer) }
                val background = page.background
                if (background != null) {
                    InsertedPageView(background, page.size, number = index + 1, overlay)
                } else {
                    val part = settled?.takeIf { it.pageWidth == pageWidthPx }?.partOf(page.id)
                    PageView(document.pages, pageLayout(page, index + 1), part, overlay)
                }
            }
        }
        val listView = PageListView(view, listState, screen, gapPx) { pagesState.value }
        PictureDropArea(document, listView::placements)
        TouchLayer(document, listView)
        LassoMenu(ink, listView::placements, lassoActions(ink, document.revisionLog))
        RevisionLogNoteBar(document.revisionLog, Modifier.align(Alignment.BottomCenter).padding(16.dp))
        PageControls(ink, pagesState.value, current, listState, Modifier.align(Alignment.BottomEnd).padding(16.dp))
    }
}

/** What the touch layer needs to find pages on screen and move them. */
private class PageListView(
    val zoom: MutableState<ZoomView>,
    val listState: LazyListState,
    val screen: ViewportSize,
    val gapPx: Int,
    val pages: () -> List<DocumentPage>,
) {
    /** Where each page on screen is right now. */
    fun placements(): List<PagePlacement> {
        val view = zoom.value
        val pageWidth = zoomedListWidth(screen, view) - gapPx * 2
        return pagePlacements(visiblePages(listState.layoutInfo), pages(), pageWidth, gapPx, view)
    }

    /** Scrolls to [mark] with it a little way down the screen, and pans sideways to its middle. */
    suspend fun scrollTo(mark: RedMark) {
        val pages = pages()
        val index = pages.indexOfFirst { it.id == mark.pageId }
        val page = pages.getOrNull(index) ?: return
        val pixelsPerPoint = (zoomedListWidth(screen, zoom.value) - gapPx * 2) / page.size.widthPt.toFloat()
        val area = withMargin(mark.box, page.size)
        val top = (area.top * pixelsPerPoint - screen.height / SCREEN_ABOVE_RED_MARK_SHARE).coerceAtLeast(0f)
        listState.scrollToItem(index, top.roundToInt())
        // Read again after the scroll, so a pinch during it isn't undone.
        val view = zoom.value
        val middle = gapPx + (area.left + area.right) / 2 * pixelsPerPoint
        zoom.value = view.panBy(view.panX - (middle - screen.width / 2f), screen.width.toFloat())
    }
}

/**
 * The ink layer over the pages: it takes every touch, writes with the pen and moves [list] with
 * fingers. [list] also moves to a Red mark picked in the Red ink list.
 */
@Composable
private fun TouchLayer(
    document: OpenDocument,
    list: PageListView,
) {
    val scope = rememberCoroutineScope()
    val flingBehavior = ScrollableDefaults.flingBehavior()
    val navigation =
        remember(list.listState, list.screen, scope, flingBehavior) {
            PageNavigation(list.zoom, list.listState, list.screen, scope, flingBehavior)
        }
    JumpToRedMark(document.redInk, list::scrollTo)
    InkLayer(
        ink = document.ink,
        placements = list::placements,
        navigation = navigation,
        penMode = document.penMode,
        gestures = document.fingerGestures,
    )
}

/** What the Lasso menu offers for a selection: Delete only when it holds strokes or a Picture. */
@Composable
private fun lassoActions(
    ink: DocumentInk,
    revisionLog: RevisionLogAdder,
): List<LassoAction> =
    listOfNotNull(
        LassoAction(R.drawable.ic_delete, stringResource(R.string.delete_selection), ink.lasso::delete)
            .takeIf { ink.lasso.selection?.holdsSomething == true },
        LassoAction(R.drawable.ic_add_mistake, stringResource(R.string.add_mistake)) {
            revisionLog.add(EntryKind.MISTAKE)
        },
        LassoAction(R.drawable.ic_add_key_point, stringResource(R.string.add_key_point)) {
            revisionLog.add(EntryKind.KEY_POINT)
        },
    )

private fun restoredPosition(
    document: OpenDocument,
    pageCount: Int,
): ReadingPosition {
    val position = document.positions.load(document.path)?.fitTo(pageCount) ?: ReadingPosition(0, ZoomLimits.MIN)
    AppLog.i("reopening ${File(document.path).name} at page ${position.pageIndex + 1}, zoom ${position.zoom}")
    return position
}

/** The page list's width at [view]'s zoom: the pages plus the gaps either side. */
private fun zoomedListWidth(
    screen: ViewportSize,
    view: ZoomView,
): Int = (screen.width * view.zoom).roundToInt()

private fun sharpMargin(screen: ViewportSize): Int = minOf(screen.width, screen.height) / SHARP_MARGIN_SHARE

/** Saves where the student is once it stops changing, and again when the Document closes. */
@Composable
private fun SavePosition(
    document: OpenDocument,
    position: () -> ReadingPosition,
) {
    LaunchedEffect(document) {
        snapshotFlow(position).collectLatest {
            delay(SAVE_DELAY_MS)
            document.positions.save(document.path, it)
        }
    }
    DisposableEffect(document) {
        onDispose { document.positions.save(document.path, position()) }
    }
}

/**
 * Lays the page list out as wide as the zoomed pages and slides it sideways under the screen; up
 * and down is the list's own scrolling.
 */
private fun Modifier.zoomedLayout(
    view: MutableState<ZoomView>,
    screen: ViewportSize,
): Modifier =
    layout { measurable, constraints ->
        val contentWidth = zoomedListWidth(screen, view.value)
        val placeable = measurable.measure(Constraints.fixed(contentWidth, constraints.maxHeight))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.place(-view.value.panX.roundToInt(), 0)
        }
    }

/**
 * The view once it stopped moving: the page width, and which part of each laid-out page shows, by
 * the page's list key (its ID), so a page an insert or remove moved never takes another's part.
 */
private data class SettledView(
    val pageWidth: Int,
    val visibleParts: Map<Any, PixelRect?>,
) {
    fun partOf(id: PageId) = SettledPart(pageWidth, visibleParts[id.value])
}

private fun settle(
    info: LazyListLayoutInfo,
    view: ZoomView,
    screen: ViewportSize,
    gapPx: Int,
): SettledView {
    val pageWidth = zoomedListWidth(screen, view) - gapPx * 2
    val parts =
        info.visibleItemsInfo.zip(visiblePages(info)).associate { (item, page) ->
            item.key to
                PlacedPage(page.top, gapPx, pageWidth, page.height).visiblePart(view.panX.roundToInt(), screen)
        }
    return SettledView(pageWidth, parts)
}

// Item offsets count from the end of the list's top padding; the screen's top is viewportStartOffset.
private fun visiblePages(info: LazyListLayoutInfo): List<VisiblePage> =
    info.visibleItemsInfo.map { VisiblePage(it.index, it.offset - info.viewportStartOffset, it.size) }
