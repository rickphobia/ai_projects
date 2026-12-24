package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import java.util.UUID

/**
 * Where pasted ink goes: with its middle at [at], wholly on page [pageId] of [widthPt] x [heightPt].
 * A null [heightPt] is a Question, which grows downwards.
 */
class PasteSpot(
    private val pageId: PageId,
    private val at: PagePoint,
    private val widthPt: Float,
    private val heightPt: Float?,
) {
    /**
     * [strokes] there: new strokes, the same as they were apart from ID and place. Only ink too big for
     * the page gets smaller.
     */
    internal fun place(strokes: List<Stroke>): List<Stroke> {
        val box = checkNotNull(boundsOf(strokes)) { "nothing to place" }
        val height = heightPt ?: Float.MAX_VALUE
        val scale = minOf(1f, widthPt / (box.right - box.left), height / (box.bottom - box.top))
        val corner = PagePoint(box.left, box.top)
        val fitting = StrokeEdit.Resize(corner, scale)
        val size = if (scale < 1f) fitting.applyTo(box) else box
        // From the page's own corner, where it fits, it can only move to where it fits too.
        val atCorner = PageRect(0f, 0f, size.right - size.left, size.bottom - size.top)
        val wanted = PageOffset(at.x - atCorner.right / 2, at.y - atCorner.bottom / 2)
        val moved = atCorner.keepOnPage(wanted, widthPt, height)
        val move = PageOffset(moved.dx - box.left, moved.dy - box.top)
        return strokes.map {
            val sized = if (scale < 1f) fitting.applyTo(it) else it
            sized.movedBy(move).copy(id = StrokeId(UUID.randomUUID().toString()), pageId = pageId)
        }
    }
}

/** What a paste put down. [staysBehind]: it was cut on a side that is closed now, so the ink is there too. */
class PastedInk(
    val strokes: List<Stroke>,
    val staysBehind: Boolean,
)

/** Ink taken with the Lasso, to paste on any side. Cut ink stays where it is until it is pasted. */
class InkClip private constructor(
    private val taken: List<Stroke>,
    private val cut: Cut?,
) {
    // Found again at the paste, as its Document may be closed by then, or closed and opened again.
    private class Cut(
        val find: () -> InkSide?,
        val after: Change?,
    )

    /** The strokes a paste will take away from where they are. */
    val leaving: Set<StrokeId> = if (cut == null) emptySet() else taken.ids()

    /** Whether the Cut is the last thing done on [side], so that an Undo there gives it up. */
    fun isLastOn(side: InkSide): Boolean = cut != null && cut.find() === side && side.lastStep === cut.after

    /** Puts the ink on [to] at [spot] as one undo step; null, changing nothing, if it can't be changed. */
    fun pasteOn(
        to: InkSide,
        spot: PasteSpot,
    ): PastedInk? {
        val from = cut?.find()?.takeIf { it.takesInk }
        val there = from?.strokes(leaving).orEmpty().associateBy { it.id }
        val placed = spot.place(taken.map { there[it.id] ?: it })
        val done =
            when {
                !to.takesInk -> false
                from == null || there.isEmpty() -> to.ink.edit { it.paste(placed) }
                from.ink === to.ink -> to.ink.edit { it.paste(placed, there.keys) }
                else -> PastedCut(from, to).make(there.keys, placed)
            }
        if (done) to.changed()
        return PastedInk(placed, staysBehind = cut != null && from == null).takeIf { done }
    }

    /** The same ink with nothing left to take away: once it was pasted, or the Cut was given up. */
    fun asCopy(): InkClip = InkClip(taken, null)

    companion object {
        /** Null if none of [ids] is on [from]. */
        fun copy(
            from: InkSide,
            ids: Set<StrokeId>,
        ): InkClip? = from.strokes(ids).takeIf { it.isNotEmpty() }?.let { InkClip(it, null) }

        /** As [copy]. [find] gives the side it is on at any later time, or null while that is closed. */
        fun cut(
            from: InkSide,
            ids: Set<StrokeId>,
            find: () -> InkSide?,
        ): InkClip? = from.strokes(ids).takeIf { it.isNotEmpty() }?.let { InkClip(it, Cut(find, from.lastStep)) }
    }
}

internal fun List<Stroke>.ids(): Set<StrokeId> = mapTo(mutableSetOf()) { it.id }
