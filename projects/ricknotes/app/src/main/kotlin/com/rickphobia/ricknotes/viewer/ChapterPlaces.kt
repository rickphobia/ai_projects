package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.session.ChapterIndex
import kotlin.math.roundToInt

/**
 * Where one Chapter is scrolled and zoomed to in one Tab. [wentTo] is the page a jump or reopen went
 * to, until the pages next move: near the end of the pages it can't reach the top of the screen, so
 * where it sits doesn't tell which page was meant.
 */
internal class ChapterPosition(
    page: Int,
    zoom: Float,
    wentTo: PageId? = null,
) {
    val list = LazyListState(page)
    val view = mutableStateOf(ZoomView(zoom, panX = 0f))
    var wentTo by mutableStateOf(wentTo)
        private set

    /** Scrolls to page [id], the Chapter's page [index], with [offset] pixels of it above the screen. */
    suspend fun goTo(
        index: Int,
        id: PageId,
        offset: Int = 0,
    ) {
        list.scrollToItem(index, offset)
        wentTo = id
    }

    /** The current page of [pages], the Chapter's, on a screen [viewportHeight] pixels high. */
    fun currentPage(
        pages: List<DocumentPage>,
        viewportHeight: Int,
    ): Int {
        val wentToIndex = pages.indexOfFirst { it.id == wentTo }
        return currentPage(visiblePages(list.layoutInfo), viewportHeight, wentToIndex) ?: list.firstVisibleItemIndex
    }

    /** The places in [pages] of those on the screen, the current one first. Compose reads it again as they move. */
    fun inView(pages: List<DocumentPage>): List<Int> {
        val info = list.layoutInfo
        val current = currentPage(pages, info.viewportSize.height)
        return (listOf(current) + visiblePages(info).map { it.index }).distinct().filter { it in pages.indices }
    }

    // The screen the pages were last laid out on.
    private var screen: ViewportSize? = null

    /**
     * The pages now show on [new], and [pageWidth] gives their width on a screen. If its size changed,
     * the current page stays the current one: its top stays where it is, or, when that is above the
     * screen, what was at the screen's top does. Call before the pages are laid out again.
     */
    fun showOn(
        new: ViewportSize,
        pages: List<DocumentPage>,
        pageWidth: (ViewportSize) -> Int,
    ) {
        val old = screen
        screen = new
        if (old == null || old == new) return
        val oldPageWidth = pageWidth(old)
        view.value = view.value.afterResize(old.width.toFloat(), new.width.toFloat())
        val current = currentPage(pages, old.height)
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == current } ?: return
        wentTo = pages.getOrNull(current)?.id
        list.requestScrollToItem(current, offsetAfterResize(-item.offset, oldPageWidth, pageWidth(new)))
    }

    /** Pans sideways to the middle of the pages on [screen]. */
    fun centre(screen: ViewportSize) {
        view.value = view.value.centred(screen.width.toFloat())
    }

    /** The student moved the pages: the current page is whichever fills the screen again. */
    fun moved() {
        wentTo = null
    }
}

/**
 * How much of a page is above the screen once its width went from [oldWidth] to [newWidth], when
 * [above] was before. It is negative when the page starts lower down.
 */
internal fun offsetAfterResize(
    above: Int,
    oldWidth: Int,
    newWidth: Int,
): Int = if (above <= 0 || oldWidth <= 0) above else (above * newWidth.toFloat() / oldWidth).roundToInt()

/** Chapter [index] of [count] on screen: the [pages] it runs over in the whole Document, and its [position]. */
internal class ShownChapter(
    val index: Int,
    val count: Int,
    val pages: IntRange,
    val position: ChapterPosition,
) {
    /**
     * Whether ‹ ›, the name and + Chapter show above the pages: always in a [notebook] that can be
     * written on, and in a [readOnly] one only when there is another Chapter to go to.
     */
    fun hasBar(
        notebook: Boolean,
        readOnly: Boolean,
    ): Boolean = notebook && (!readOnly || count > 1)

    /** The only Chapter keeps its name: the Ink file leaves a lone Chapter out, so a new one would be lost. */
    fun canRename(readOnly: Boolean): Boolean = !readOnly && count > 1

    val hasPrevious: Boolean get() = index > 0
    val hasNext: Boolean get() = index < count - 1
}

/**
 * Which Chapter one Tab shows, and where it left each of the others. Chapters go by number, which
 * stays the same when a Chapter's first page is removed. Used from the main thread only.
 */
internal class ChapterPlaces {
    private var selected by mutableStateOf<Int?>(null)
    private val places = mutableMapOf<Int, ChapterPosition>()

    // The Chapter last on screen, whose zoom a newly visited one takes on.
    private var current: ChapterPosition? = null

    // Where the Tab was when it was hidden, and the page that was, which may move while it is.
    private var hidden: ReadingPosition? = null
    private var hiddenPage: PageId? = null

    /** Picks Chapter [index]; false if it was picked already. */
    fun select(index: Int): Boolean = (selected != index).also { selected = index }

    /** Where Chapter [index] opens in the whole Document: where it was left, or its first page. */
    fun positionOf(
        index: Int,
        chapters: ChapterIndex,
    ): ReadingPosition {
        val place = places[index]
        val page = chapters.starts[index] + (place?.list?.firstVisibleItemIndex ?: 0)
        return ReadingPosition(page, (place ?: current)?.view?.value?.zoom ?: ZoomLimits.FILL_WIDTH)
    }

    /**
     * Opens the Chapter holding page [ReadingPosition.pageIndex] of [pages], at [restored], or the first
     * page if there is no such page; the Chapter's number.
     */
    fun reopen(
        restored: ReadingPosition,
        pages: List<DocumentPage>,
        chapters: ChapterIndex,
    ): Int {
        val page = restored.pageIndex.takeIf { it in pages.indices } ?: 0
        val index = pages.getOrNull(page)?.let { chapters.chapterFor(it.id) } ?: 0
        // Split can reopen an existing Tab with the other Pane's page and zoom.
        if (restored != hidden) places.remove(index)
        hidden = null
        current =
            places.getOrPut(index) {
                ChapterPosition(page - chapters.starts[index], restored.zoom, pages.getOrNull(page)?.id)
            }
        selected = index
        return index
    }

    /** The Chapter to show: [target] if a jump asks for one, else the one picked last. Call [reopen] first. */
    fun show(
        chapters: ChapterIndex,
        pageCount: Int,
        target: Int? = null,
    ): ShownChapter {
        val starts = chapters.starts
        forgetPast(starts.size)
        val index = (target ?: selected ?: 0).coerceIn(starts.indices)
        val zoom = current?.view?.value?.zoom ?: ZoomLimits.FILL_WIDTH
        val position = places.getOrPut(index) { ChapterPosition(0, zoom) }
        current = position
        val end = starts.getOrNull(index + 1) ?: pageCount
        return ShownChapter(index, starts.size, starts[index] until end, position)
    }

    /** The Tab went out of sight at [position] in [pages], the pages the viewer shows. */
    fun hide(
        position: ReadingPosition,
        pages: List<DocumentPage>,
    ) {
        hidden = position
        hiddenPage = pages.getOrNull(position.pageIndex)?.id
    }

    /** Where a hidden Tab's page is after another Tab changed the Document, or null if it hasn't moved. */
    fun follow(
        pages: List<DocumentPage>,
        chapters: ChapterIndex,
    ): ReadingPosition? {
        forgetPast(chapters.starts.size)
        val index = pages.indexOfFirst { it.id == hiddenPage }
        val moved = hidden?.takeIf { index >= 0 && it.pageIndex != index } ?: return null
        return moved.copy(pageIndex = index).also { hidden = it }
    }

    // Undoing + Chapter takes a Chapter away. If redo brings it back, it starts at its first page.
    private fun forgetPast(count: Int) {
        places.keys.removeAll { it >= count }
    }
}
