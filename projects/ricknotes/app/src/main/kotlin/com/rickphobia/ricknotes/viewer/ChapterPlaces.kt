package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.session.ChapterIndex

/** Where one Chapter is scrolled and zoomed to in one Tab. */
internal class ChapterPosition(
    page: Int,
    zoom: Float,
) {
    val list = LazyListState(page)
    val view = mutableStateOf(ZoomView(zoom, panX = 0f))
}

/** Chapter [index] of [count] on screen: the [pages] it runs over in the whole Document, and its [position]. */
internal class ShownChapter(
    val index: Int,
    val count: Int,
    val pages: IntRange,
    val position: ChapterPosition,
) {
    /** ‹ › and the name show only once there is another Chapter to go to. */
    val hasBar: Boolean get() = count > 1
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
        return ReadingPosition(page, (place ?: current)?.view?.value?.zoom ?: ZoomLimits.MIN)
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
        current = places.getOrPut(index) { ChapterPosition(page - chapters.starts[index], restored.zoom) }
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
        val position = places.getOrPut(index) { ChapterPosition(0, current?.view?.value?.zoom ?: ZoomLimits.MIN) }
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
