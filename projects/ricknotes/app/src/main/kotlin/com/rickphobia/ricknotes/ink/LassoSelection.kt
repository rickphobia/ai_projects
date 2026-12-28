package com.rickphobia.ricknotes.ink

import androidx.compose.runtime.mutableStateListOf
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.InkLanding
import com.rickphobia.ricknotes.core.session.PageOffset
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.StrokeEdit
import com.rickphobia.ricknotes.core.session.boundsOf

/**
 * How far round its strokes a selection's box reaches, in PDF points: about 2 mm, so a selection of
 * one thin stroke is still easy to grab with the pen.
 */
internal const val SELECTION_MARGIN_PT = 6f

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
 * The [pictures] the loop went round as well go along with every move, Copy and Cut of the strokes.
 * Resizing, recolouring and deleting stay for the strokes only. While dragged onto another page or
 * placed with Move, [landing] holds where it shows.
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
    val landing: InkLanding? = null,
) {
    /** The page the selection is shown on now: another page while the pen holds it there. */
    val shownOn: PageId get() = landing?.pageId ?: pageId

    /** Where the selection is shown while the pen has it: dragged, resized or landing, not yet saved. */
    val shown: PageRect get() = landing?.applyTo(bounds) ?: (resized ?: resize?.applyTo(bounds) ?: bounds).movedBy(drag)

    /** The box shown round the selection, where it is being dragged to; a pen down inside it grabs it. */
    val box: PageRect get() = if (picture != null) shown else shown.grownBy(SELECTION_MARGIN_PT)

    /** Every Picture that moves with this selection: the single tapped one, or the ones in the loop. */
    val movedPictures: Set<PictureId> get() = picture?.let(::setOf) ?: pictures

    /** What letting go of the dragged strokes does to them, or null when they are where and as they were. */
    val strokeEdit: StrokeEdit?
        get() = resize?.takeIf { it.scale != 1f } ?: StrokeEdit.Move(drag).takeIf { !drag.isZero }

    /** The landing when this drag ends as a move that changes something, else null. */
    val moveLanding: InkLanding?
        get() =
            when {
                resize != null || resized != null -> {
                    null
                }

                landing != null && (landing.pageId != pageId || landing.resize != null || !landing.offset.isZero) -> {
                    landing
                }

                !drag.isZero -> {
                    InkLanding(pageId, resize = null, offset = drag)
                }

                else -> {
                    null
                }
            }

    /** The selection once the strokes are saved as [shown], ready for the next drag. */
    fun settled() = copy(bounds = shown, drag = NOT_MOVED, resize = null, landing = null)

    /**
     * The selection once a move landed on [target], ready for the next drag. [held] is the box round
     * everything that moved, before the move.
     */
    fun landed(
        target: InkLanding,
        held: PageRect,
    ): LassoSelection {
        // Pictures follow the move, so keeping the old loop would leave the old spot or miss moved Pictures.
        // Ink alone on its page keeps the loop so a Snip or Revision log Entry still covers the same area.
        val movedLoop = target.pageId != pageId || picture != null || pictures.isNotEmpty()
        return copy(
            pageId = target.pageId,
            bounds = target.applyTo(bounds),
            loopBounds = if (movedLoop) target.applyTo(held) else loopBounds,
            drag = NOT_MOVED,
            resize = null,
            resized = null,
            landing = null,
        )
    }

    /** The part of the page a Snip of this selection shows: the loop and the strokes, wherever they are now. */
    val snipArea: PageRect get() = loopBounds.union(bounds)

    /** Whether there is anything to move or delete: one of no strokes and no Picture has nothing. */
    val holdsSomething: Boolean get() = ids.isNotEmpty() || picture != null

    /** The corner that resizes the selection: on the page, even when the [box] reaches past its edge. */
    fun corner(
        pageWidthPt: Float,
        pageHeightPt: Float,
    ) = PagePoint(minOf(box.right, pageWidthPt), minOf(box.bottom, pageHeightPt))
}

internal fun Picture.rect() = PageRect(left, top, left + widthPt, top + heightPt)

internal fun Picture.selection() = LassoSelection(pageId, emptySet(), rect(), rect(), picture = id)

/** These strokes selected, all of one page, or null if there are none. */
internal fun List<Stroke>.selection(): LassoSelection? =
    boundsOf(this)?.let { LassoSelection(first().pageId, map { stroke -> stroke.id }.toSet(), it, it) }

internal fun PictureFrame.rect() = PageRect(left, top, left + widthPt, top + heightPt)

internal fun PageRect.frame() = PictureFrame(left, top, right - left, bottom - top)
