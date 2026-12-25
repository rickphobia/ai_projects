package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import java.nio.file.Path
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
     * [piece] there: new strokes and Pictures, the same as they were apart from ID and place. Only ink too
     * big for the page gets smaller.
     */
    internal fun place(piece: InkPiece): InkPiece {
        val box = checkNotNull(piece.bounds()) { "nothing to place" }
        val height = heightPt ?: Float.MAX_VALUE
        val scale = minOf(1f, widthPt / (box.right - box.left), height / (box.bottom - box.top))
        val corner = PagePoint(box.left, box.top)
        val fitting = StrokeEdit.Resize(corner, scale).takeIf { scale < 1f }
        val size = fitting?.applyTo(box) ?: box
        // From the page's own corner, where it fits, it can only move to where it fits too.
        val atCorner = PageRect(0f, 0f, size.right - size.left, size.bottom - size.top)
        val wanted = PageOffset(at.x - atCorner.right / 2, at.y - atCorner.bottom / 2)
        val moved = atCorner.keepOnPage(wanted, widthPt, height)
        val move = PageOffset(moved.dx - box.left, moved.dy - box.top)
        return InkPiece(
            piece.strokes.map {
                val sized = fitting?.applyTo(it) ?: it
                sized.movedBy(move).copy(id = StrokeId(newId()), pageId = pageId)
            },
            piece.pictures.map {
                val sized = fitting?.applyTo(it.box) ?: it.box
                it.filling(sized.movedBy(move)).copy(id = PictureId(newId()), pageId = pageId)
            },
        )
    }

    private fun newId() = UUID.randomUUID().toString()
}

/**
 * What a paste put down. [staysBehind]: it was cut on a side that is closed now, so the ink is there too.
 * [leftPictures]: there were Pictures with it, which a Question can't hold, so they are only where they were.
 */
class PastedInk(
    val strokes: List<Stroke>,
    val pictures: List<Picture>,
    val staysBehind: Boolean,
    val leftPictures: Boolean,
)

/**
 * Ink taken with the Lasso, strokes and the Pictures among them, to paste on any side. Cut ink stays where it
 * is until it is pasted. [assets] is where the Pictures' images are.
 */
class InkClip private constructor(
    private val taken: InkPiece,
    private val assets: Path?,
    private val cut: Cut?,
) {
    // Found again at the paste, as its Document may be closed by then, or closed and opened again.
    private class Cut(
        val find: () -> InkSide?,
        val after: Change?,
    )

    /** The strokes a paste will take away from where they are. */
    val leaving: Set<StrokeId> = if (cut == null) emptySet() else taken.ids.strokes

    /** The Pictures it takes away with them, unless it is on a Question. */
    val leavingPictures: Set<PictureId> = if (cut == null) emptySet() else taken.ids.pictures

    val holdsPicture: Boolean get() = taken.pictures.isNotEmpty()

    /** Whether the Cut is the last thing done on [side], so that an Undo there gives it up. */
    fun isLastOn(side: InkSide): Boolean = cut != null && cut.find() === side && side.lastStep === cut.after

    /**
     * Copies the Pictures' images into the Document of [to], so that [pasteOn] can put the Pictures there,
     * and gives their names in it. None are needed in the Document they are from, or for a Question.
     * It reads and writes whole images: call it off the main thread.
     *
     * @throws PictureNotPlaced if one can't be copied.
     */
    fun bringImages(to: InkSide): Map<Path, String> {
        val target = to.ink.assets?.takeIf { it.folder != assets } ?: return emptyMap()
        return target.bringIn(taken.pictures.mapNotNull { it.image }.toSet())
    }

    /**
     * Puts the ink on [to] at [spot] as one undo step; null, changing nothing, if it can't be changed or the
     * images aren't there. [images] are those of [bringImages], for Pictures from another Document.
     */
    fun pasteOn(
        to: InkSide,
        spot: PasteSpot,
        images: Map<Path, String> = emptyMap(),
    ): PastedInk? {
        if (!to.takesInk) return null
        val wanted = if (to.holdsPictures) taken else InkPiece(taken.strokes)
        val from = cut?.find()?.takeIf { it.takesInk }
        val there = from?.piece(wanted.ids) ?: InkPiece(emptyList())
        return wanted
            .asIn(there)
            .withImagesOf(to, images)
            ?.takeIf { !it.isEmpty }
            ?.let(spot::place)
            ?.takeIf { put(it, to, from, there.ids) }
            ?.let { placed ->
                PastedInk(
                    placed.strokes,
                    placed.pictures,
                    staysBehind = cut != null && from == null,
                    leftPictures = holdsPicture && !to.holdsPictures,
                )
            }
    }

    // [leaving] are those of a Cut that are still [from] where it was made.
    private fun put(
        placed: InkPiece,
        to: InkSide,
        from: InkSide?,
        leaving: InkIds,
    ): Boolean {
        val done =
            when {
                from == null || leaving.isEmpty -> to.ink.edit { it.paste(placed) }
                from.ink === to.ink -> to.ink.edit { it.paste(placed, leaving) }
                else -> PastedCut(from, to).make(leaving, placed)
            }
        if (done) to.changed()
        return done
    }

    // Null if an image isn't there: a Picture without one would be an empty spot on the page.
    private fun InkPiece.withImagesOf(
        to: InkSide,
        images: Map<Path, String>,
    ): InkPiece? {
        if (to.ink.assets?.folder == assets) return this
        val named = pictures.mapNotNull { picture -> images[picture.image]?.let { picture.copy(imageFile = it) } }
        return copy(pictures = named).takeIf { named.size == pictures.size }
    }

    private val Picture.image: Path? get() = assets?.resolve(imageFile)

    /** The same ink with nothing left to take away: once it was pasted, or the Cut was given up. */
    fun asCopy(): InkClip = InkClip(taken, assets, null)

    companion object {
        /** Null if none of [ids] and [pictures] is on [from]. */
        fun copy(
            from: InkSide,
            ids: Set<StrokeId>,
            pictures: Set<PictureId> = emptySet(),
        ): InkClip? = take(from, InkIds(ids, pictures), null)

        /** As [copy]. [find] gives the side it is on at any later time, or null while that is closed. */
        fun cut(
            from: InkSide,
            ids: Set<StrokeId>,
            pictures: Set<PictureId> = emptySet(),
            find: () -> InkSide?,
        ): InkClip? = take(from, InkIds(ids, pictures), Cut(find, from.lastStep))

        private fun take(
            from: InkSide,
            ids: InkIds,
            cut: Cut?,
        ) = from.piece(ids).takeIf { !it.isEmpty }?.let { InkClip(it, from.ink.assets?.folder, cut) }
    }
}
