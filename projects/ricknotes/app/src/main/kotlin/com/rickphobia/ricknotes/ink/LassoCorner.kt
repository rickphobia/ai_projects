package com.rickphobia.ricknotes.ink

import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.session.PageRect

// How far round the selection's box a pen down grabs it to move, in dp.
private const val GRAB_MARGIN_DP = 12f

// How far from the corner the touch area reaches outward (and at most inward), in dp.
private const val RESIZE_TOUCH_DP = 24f

// Far enough from the selection's box that the pen reaches the whole corner, not the menu.
internal val LASSO_MENU_GAP = RESIZE_TOUCH_DP.dp

// The side length of the square drawn on the corner, in dp.
private const val RESIZE_SQUARE_DP = 12f

// How far into the box the corner's touch area and drawn square reach at most, as a share of the box.
private const val CORNER_SHARE = 0.3f

private fun grabMarginPt(
    pixelsPerPoint: Float,
    density: Float,
): Float = GRAB_MARGIN_DP * density / pixelsPerPoint

/**
 * The touch area for [this] selection's bottom-right corner on [page], in page points: 24 dp outward,
 * and at most 30% of the on-page box (capped at 24 dp) inward, so the middle of the box still moves it.
 */
internal fun LassoSelection.cornerTouchArea(
    page: PagePlacement,
    density: Float,
): PageRect {
    val corner = corner(page.widthPt, page.heightPt)
    val reach = RESIZE_TOUCH_DP * density / page.pixelsPerPoint
    val inwardX = minOf(reach, (corner.x - box.left).coerceAtLeast(0f) * CORNER_SHARE)
    val inwardY = minOf(reach, (corner.y - box.top).coerceAtLeast(0f) * CORNER_SHARE)
    return PageRect(corner.x - inwardX, corner.y - inwardY, corner.x + reach, corner.y + reach)
}

/**
 * The square drawn on [this] selection's resize corner, in page points: 12 dp a side. Its inward part
 * is 6 dp or at most 30% of the on-page box, and the rest goes outward, so on a tiny box it shifts
 * outward and always stays inside [cornerTouchArea].
 */
internal fun LassoSelection.cornerSquare(
    pageWidthPt: Float,
    pageHeightPt: Float,
    pixelsPerPoint: Float,
    density: Float,
): PageRect {
    val corner = corner(pageWidthPt, pageHeightPt)
    val side = RESIZE_SQUARE_DP * density / pixelsPerPoint
    val inwardX = minOf(side / 2, (corner.x - box.left).coerceAtLeast(0f) * CORNER_SHARE)
    val inwardY = minOf(side / 2, (corner.y - box.top).coerceAtLeast(0f) * CORNER_SHARE)
    val left = corner.x - inwardX
    val top = corner.y - inwardY
    return PageRect(left, top, left + side, top + side)
}

/** Whether a pen down at [point] on [page] grabs [this] selection to move it. */
internal fun LassoSelection.grabbedAt(
    page: PagePlacement,
    point: PagePoint,
    density: Float,
): Boolean =
    holdsSomething && page.pageId == shownOn && point in box.grownBy(grabMarginPt(page.pixelsPerPoint, density))

/** Whether a pen down at [point] on [page] grabs [this] selection's bottom-right corner to resize it. */
internal fun LassoSelection.cornerAt(
    page: PagePlacement,
    point: PagePoint,
    density: Float,
): Boolean = holdsSomething && page.pageId == shownOn && point in cornerTouchArea(page, density)

/**
 * Whether a finger tap at [point] on [page] is on [this] selection: inside its box with the grab
 * margin, or on its resize corner. True inside a selection holding no strokes (a loop round printed text).
 */
internal fun LassoSelection.hitByTap(
    page: PagePlacement,
    point: PagePoint,
    density: Float,
): Boolean =
    page.pageId == shownOn &&
        (point in box.grownBy(grabMarginPt(page.pixelsPerPoint, density)) || cornerAt(page, point, density))
