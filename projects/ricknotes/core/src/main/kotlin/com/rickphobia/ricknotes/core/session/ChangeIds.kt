package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.StrokeId

internal val EMPTY_IDS = InkIds(emptySet())

internal fun InkIds.intersects(other: InkIds): Boolean =
    strokes.any { it in other.strokes } || pictures.any { it in other.pictures }

internal operator fun InkIds.plus(other: InkIds): InkIds =
    when {
        isEmpty -> other
        other.isEmpty -> this
        else -> InkIds(strokes + other.strokes, pictures + other.pictures)
    }

internal fun InkPiece.without(ids: InkIds): InkPiece =
    InkPiece(
        strokes.filterNot { it.id in ids.strokes },
        pictures.filterNot { it.id in ids.pictures },
    )

/** Every stroke and Picture ID named by this change, of any kind. */
internal fun Change.ids(): InkIds =
    when (this) {
        is Change.ChaptersChanged -> page?.ids() ?: EMPTY_IDS
        is Change.PageInserted -> InkIds(emptySet(), setOfNotNull(picture?.id))
        is Change.PageRemoved -> removedIds(this)
        is Change.Added -> InkIds(setOf(stroke.id))
        is Change.Placed -> InkIds(emptySet(), setOf(picture.id))
        is Change.Reframed -> InkIds(emptySet(), setOf(before.id, after.id))
        is Change.Deleted -> InkIds(emptySet(), setOf(deleted.value.id))
        is Change.Erased -> piece.ids
        is Change.Pasted -> piece.ids
        is Change.Moved -> cut.piece.ids + pasted.piece.ids
        is Change.Half -> change.ids()
        is Change.Edited -> InkIds(before.ids() + after.ids() + hidden)
        is Change.Relocated -> before.ids + after.ids
    }

private fun removedIds(removed: Change.PageRemoved): InkIds =
    InkIds(
        removed.strokes.mapTo(mutableSetOf<StrokeId>()) { it.value.id },
        removed.pictures.mapTo(mutableSetOf<PictureId>()) { it.value.id },
    )

/**
 * This change without the items named in [ids]: the same object if it has none of them, a copy
 * without them, or null when nothing of it is left. A page removal and a Chapter change around one
 * stay even when empty, so the page itself stays.
 */
internal fun Change.without(ids: InkIds): Change? =
    when (this) {
        is Change.Edited -> withoutEdited(ids)
        is Change.Erased -> withoutErased(ids)
        is Change.Relocated -> withoutRelocated(ids)
        is Change.Reframed -> if (before.id in ids.pictures) null else this
        is Change.Deleted -> if (deleted.value.id in ids.pictures) null else this
        is Change.PageRemoved -> withoutPageRemoved(ids)
        is Change.ChaptersChanged -> withoutChaptersChanged(ids)
        else -> this
    }

private fun Change.Edited.withoutEdited(ids: InkIds): Change? {
    val leftBefore = before.filterNot { it.id in ids.strokes }
    val leftHidden = hidden - ids.strokes
    return when {
        leftBefore.size == before.size && leftHidden.size == hidden.size -> this
        leftBefore.isEmpty() -> null
        else -> Change.Edited(leftBefore, after.filterNot { it.id in ids.strokes }, leftHidden)
    }
}

private fun Change.Erased.withoutErased(ids: InkIds): Change? {
    val leftStrokes = erased.filterNot { it.value.id in ids.strokes }
    val leftPictures = pictures.filterNot { it.value.id in ids.pictures }
    return when {
        leftStrokes.size == erased.size && leftPictures.size == pictures.size -> this
        leftStrokes.isEmpty() && leftPictures.isEmpty() -> null
        else -> Change.Erased(leftStrokes, leftPictures)
    }
}

private fun Change.Relocated.withoutRelocated(ids: InkIds): Change? {
    val leftBefore = before.without(ids)
    return when {
        leftBefore.strokes.size == before.strokes.size && leftBefore.pictures.size == before.pictures.size -> this
        leftBefore.isEmpty -> null
        else -> Change.Relocated(leftBefore, after.without(ids))
    }
}

private fun Change.PageRemoved.withoutPageRemoved(ids: InkIds): Change.PageRemoved {
    val leftStrokes = strokes.filterNot { it.value.id in ids.strokes }
    val leftPictures = pictures.filterNot { it.value.id in ids.pictures }
    return if (leftStrokes.size == strokes.size && leftPictures.size == pictures.size) {
        this
    } else {
        copy(strokes = leftStrokes, pictures = leftPictures)
    }
}

private fun Change.ChaptersChanged.withoutChaptersChanged(ids: InkIds): Change.ChaptersChanged {
    val next = page?.without(ids)
    return if (next === page) this else copy(page = next)
}
