package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.StrokeId

/** Every stroke and Picture ID named by this change, of any kind. */
internal fun Change.ids(): InkIds =
    when (this) {
        is Change.Added -> InkIds(setOf(stroke.id))
        is Change.Erased -> piece.ids
        is Change.Pasted -> piece.ids
        is Change.Moved -> cut.piece.ids + pasted.piece.ids
        is Change.Half -> change.ids()
        is Change.Edited -> InkIds(before.ids() + after.ids() + hidden)
        is Change.Relocated -> before.ids + after.ids
        else -> pageOrPictureIds(this)
    }

private fun pageOrPictureIds(change: Change): InkIds =
    when (change) {
        is Change.ChaptersChanged -> change.page?.ids() ?: EMPTY_IDS
        is Change.PageInserted -> InkIds(emptySet(), setOfNotNull(change.picture?.id))
        is Change.PageRemoved -> removedIds(change)
        is Change.Placed -> InkIds(emptySet(), setOf(change.picture.id))
        is Change.Reframed -> InkIds(emptySet(), setOf(change.before.id, change.after.id))
        is Change.Deleted -> InkIds(emptySet(), setOf(change.deleted.value.id))
        else -> error("unexpected change $change")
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
