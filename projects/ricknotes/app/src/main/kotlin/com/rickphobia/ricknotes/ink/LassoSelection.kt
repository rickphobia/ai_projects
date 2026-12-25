package com.rickphobia.ricknotes.ink

import androidx.compose.runtime.mutableStateListOf
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.PageOffset
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.StrokeEdit
import com.rickphobia.ricknotes.core.session.boundsOf

/**
 * How far round its strokes a selection's box reaches, in PDF points: about 2 mm, so a selection of
 * one thin stroke is still easy to grab with the pen.
 */
internal const val SELECTION_MARGIN_PT = 6f

/** How far from a selection's corner a pen down grabs the corner to resize it, in PDF points. */
internal const val RESIZE_HANDLE_PT = 14f

// How far into the box of selected strokes the corner reaches at most, as a share of the box.
private const val STROKES_CORNER_SHARE = 0.3f

internal val NOT_MOVED = PageOffset(0f, 0f)

/** A loop the Lasso is drawing on [pageId], in page points. */
internal class LassoLoop(
    val pageId: PageId,
) {
    val points = mutableStateListOf<PagePoint>()
}

/**
 * What the Lasso selected on [pageId]: the strokes [ids], or the Picture [picture], inside [bounds],
 * dragged [drag] from where they are, and the rectangle round the loop drawn, [loopBounds]. A loop
 * round no strokes still selects its rectangle, so a printed question can be added to a Revision
 * log; [bounds] is then the loop's rectangle. A Picture being resized has its new size in [resized],
 * and strokes theirs in [resize].
 *
 * The [pictures] the loop went round as well go along with a Copy or Cut of the strokes. Moving, resizing
 * and deleting are for the strokes only.
 */
internal data class LassoSelection(
    val pageId: PageId,
    val ids: Set<StrokeId>,
    val bounds: PageRect,
    val loopBounds: PageRect,
    val drag: PageOffset = NOT_MOVED,
    val picture: PictureId? = null,
    val resized: PageRect? = null,
    val resize: StrokeEdit.Resize? = null,
    val pictures: Set<PictureId> = emptySet(),
) {
    /** Where the selection is shown while the pen has it: dragged or resized, not yet saved. */
    val shown: PageRect get() = (resized ?: resize?.applyTo(bounds) ?: bounds).movedBy(drag)

    /** The box shown round the selection, where it is being dragged to; a pen down inside it grabs it. */
    val box: PageRect get() = if (picture != null) shown else shown.grownBy(SELECTION_MARGIN_PT)

    /** What letting go of the dragged strokes does to them, or null when they are where and as they were. */
    val strokeEdit: StrokeEdit?
        get() = resize?.takeIf { it.scale != 1f } ?: StrokeEdit.Move(drag).takeIf { !drag.isZero }

    /** The selection once the strokes are saved as [shown], ready for the next drag. */
    fun settled() = copy(bounds = shown, drag = NOT_MOVED, resize = null)

    /** The part of the page a Snip of this selection shows: the loop and the strokes, wherever they are now. */
    val snipArea: PageRect get() = loopBounds.union(bounds)

    /** Whether there is anything to move or delete: one of no strokes and no Picture has nothing. */
    val holdsSomething: Boolean get() = ids.isNotEmpty() || picture != null

    /** Whether a pen down at [point] on [onPage] grabs this selection. */
    fun grabbedAt(
        onPage: PageId,
        point: PagePoint,
    ): Boolean = holdsSomething && onPage == pageId && point in box.grownBy(RESIZE_HANDLE_PT / 2)

    /** The corner that resizes the selection: on the page, even when the [box] reaches past its edge. */
    fun corner(
        pageWidthPt: Float,
        pageHeightPt: Float,
    ) = PagePoint(minOf(box.right, pageWidthPt), minOf(box.bottom, pageHeightPt))

    /** Whether a pen down at [point] on [page] grabs the selection's bottom-right corner. */
    fun cornerAt(
        page: PagePlacement,
        point: PagePoint,
    ): Boolean {
        if (!holdsSomething || page.pageId != pageId) return false
        val corner = corner(page.widthPt, page.heightPt)
        // A small box of strokes can still be moved by its middle.
        val most = if (picture != null) 1f else STROKES_CORNER_SHARE
        val across = minOf(RESIZE_HANDLE_PT, (corner.x - box.left) * most)
        val down = minOf(RESIZE_HANDLE_PT, (corner.y - box.top) * most)
        return point.x - corner.x in -across..RESIZE_HANDLE_PT && point.y - corner.y in -down..RESIZE_HANDLE_PT
    }
}

internal fun Picture.rect() = PageRect(left, top, left + widthPt, top + heightPt)

internal fun Picture.selection() = LassoSelection(pageId, emptySet(), rect(), rect(), picture = id)

/** These strokes selected, all of one page, or null if there are none. */
internal fun List<Stroke>.selection(): LassoSelection? =
    boundsOf(this)?.let { LassoSelection(first().pageId, map { stroke -> stroke.id }.toSet(), it, it) }

internal fun PictureFrame.rect() = PageRect(left, top, left + widthPt, top + heightPt)

internal fun PageRect.frame() = PictureFrame(left, top, right - left, bottom - top)
