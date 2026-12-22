package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.lazy.LazyListLayoutInfo
import com.rickphobia.ricknotes.core.ink.PageId

/** A page the list has laid out: [top] is its distance from the screen's top, in pixels. */
data class VisiblePage(
    val index: Int,
    val top: Int,
    val height: Int,
)

/** The pages [info] has laid out. */
internal fun visiblePages(info: LazyListLayoutInfo): List<VisiblePage> =
    // Item offsets count from the end of the list's top padding; the screen's top is viewportStartOffset.
    info.visibleItemsInfo.map { VisiblePage(it.index, it.offset - info.viewportStartOffset, it.size) }

/**
 * The page filling most of the screen, the earlier one on a tie, or null if none is laid out. The
 * page a jump or reopen [wentTo] is the current page for as long as it shows, so saving the current
 * page and reopening there never drifts to another one.
 */
fun currentPage(
    visible: List<VisiblePage>,
    viewportHeight: Int,
    wentTo: Int? = null,
): Int? =
    wentTo?.takeIf { page -> visible.any { it.index == page && it.shownHeight(viewportHeight) > 0 } }
        ?: visible.sortedBy { it.index }.maxByOrNull { it.shownHeight(viewportHeight) }?.index

/** Whether page [index] is on screen from top to bottom, or fills the screen's height. */
fun showsWhole(
    visible: List<VisiblePage>,
    viewportHeight: Int,
    index: Int,
): Boolean = visible.any { it.index == index && it.shownHeight(viewportHeight) >= minOf(it.height, viewportHeight) }

private fun VisiblePage.shownHeight(viewportHeight: Int): Int =
    (minOf(top + height, viewportHeight) - maxOf(top, 0)).coerceAtLeast(0)

/** The page index for a page number typed by the student, or null if no such page exists. */
fun pageIndexFromNumber(
    typed: String,
    pageCount: Int,
): Int? =
    typed
        .trim()
        .toIntOrNull()
        ?.takeIf { it in 1..pageCount }
        ?.minus(1)

/** The page a typed number means, counted like the page indicator: within [shown], the Chapter's pages. */
internal fun pageFromNumber(
    typed: String,
    shown: List<DocumentPage>,
): PageId? = pageIndexFromNumber(typed, shown.size)?.let { shown[it].id }
