package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId

internal val EMPTY_IDS = InkIds(emptySet())

/** Strokes and Pictures that are copied, cut and pasted together, each kind in drawing order. */
internal data class InkPiece(
    val strokes: List<Stroke>,
    val pictures: List<Picture> = emptyList(),
) {
    val isEmpty: Boolean get() = strokes.isEmpty() && pictures.isEmpty()
    val ids: InkIds get() = InkIds(strokes.ids(), pictures.mapTo(mutableSetOf()) { it.id })
    val pageIds: Set<PageId> get() = strokes.map { it.pageId }.toSet() + pictures.map { it.pageId }

    /** This, with whatever is in [there] too as it is there. */
    fun asIn(there: InkPiece): InkPiece {
        val strokesThere = there.strokes.associateBy { it.id }
        val picturesThere = there.pictures.associateBy { it.id }
        return InkPiece(strokes.map { strokesThere[it.id] ?: it }, pictures.map { picturesThere[it.id] ?: it })
    }

    /** The smallest rectangle round all of it, or null if it is empty. */
    fun bounds(): PageRect? = (listOfNotNull(boundsOf(strokes)) + pictures.map { it.box }).reduceOrNull(PageRect::union)

    /** This piece without the strokes and Pictures named in [ids]. */
    fun without(ids: InkIds): InkPiece =
        InkPiece(
            strokes.filterNot { it.id in ids.strokes },
            pictures.filterNot { it.id in ids.pictures },
        )
}

/** Which strokes and Pictures: the IDs of an [InkPiece]. */
internal data class InkIds(
    val strokes: Set<StrokeId>,
    val pictures: Set<PictureId> = emptySet(),
) {
    val isEmpty: Boolean get() = strokes.isEmpty() && pictures.isEmpty()

    fun intersects(other: InkIds): Boolean =
        strokes.any { it in other.strokes } || pictures.any { it in other.pictures }

    operator fun plus(other: InkIds): InkIds =
        when {
            isEmpty -> other
            other.isEmpty -> this
            else -> InkIds(strokes + other.strokes, pictures + other.pictures)
        }
}

/** Those of [ids] that are here, as they are now. */
internal fun InkHistory.piece(ids: InkIds) =
    InkPiece(strokes.filter { it.id in ids.strokes }, pictures.filter { it.id in ids.pictures })

internal fun List<Stroke>.ids(): Set<StrokeId> = mapTo(mutableSetOf()) { it.id }

internal val Picture.box: PageRect get() = PageRect(left, top, left + widthPt, top + heightPt)

/** The same Picture filling [box]. */
internal fun Picture.filling(box: PageRect) =
    copy(left = box.left, top = box.top, widthPt = box.right - box.left, heightPt = box.bottom - box.top)
