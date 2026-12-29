package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.inkfile.InkPage
import com.rickphobia.ricknotes.core.redink.RedMarks

// Undo on the other side of a Cut may have dropped an earlier edit, erasure or move since this step first ran.
internal fun Change.forRedo(content: InkContent): Change =
    when (this) {
        is Change.PageRemoved -> {
            content.removalOf(removed)
        }

        is Change.ChaptersChanged -> {
            copy(page = page?.forRedo(content))
        }

        is Change.Erased -> {
            content.erasure(piece.ids)
        }

        is Change.Deleted -> {
            content.pictures
                .withIndex()
                .firstOrNull { it.value.id == deleted.value.id }
                ?.let(Change::Deleted) ?: this
        }

        is Change.Moved -> {
            Change.Moved(content.erasure(cut.piece.ids), pasted)
        }

        is Change.Half -> {
            halfForRedo(content)
        }

        is Change.Edited -> {
            editedForRedo(content)
        }

        is Change.Relocated -> {
            relocatedForRedo(content)
        }

        is Change.Reframed -> {
            content.pictures
                .firstOrNull { it.id == before.id }
                ?.let { Change.Reframed(it, it.withChanges(before, after)) } ?: this
        }

        is Change.Added, is Change.PageInserted, is Change.Placed, is Change.Pasted -> {
            this
        }
    }

internal fun InkContent.removalOf(page: IndexedValue<InkPage>) =
    Change.PageRemoved(
        page,
        strokes.withIndex().filter { it.value.pageId == page.value.id },
        pictures.withIndex().filter { it.value.pageId == page.value.id },
    )

internal fun InkContent.erasure(ids: InkIds) =
    Change.Erased(
        strokes.withIndex().filter { it.value.id in ids.strokes },
        pictures.withIndex().filter { it.value.id in ids.pictures },
    )

internal fun InkContent.madeRed(
    before: List<Stroke>,
    after: List<Stroke>,
): Set<StrokeId> = (RedMarks.redInk(after) - RedMarks.redInk(before).toSet() - hiddenStrokes).toSet()

private fun Change.Half.halfForRedo(content: InkContent): Change.Half {
    if (change !is Change.Erased) return this
    val erased = content.erasure(change.piece.ids)
    return Change.Half(erased, cut, erased.piece)
}

private fun Change.Edited.editedForRedo(content: InkContent): Change.Edited {
    val ids = before.ids()
    val nowBefore = content.strokes.filter { it.id in ids }
    val nowAfter = nowBefore.withStrokeChanges(before, after)
    return Change.Edited(nowBefore, nowAfter, content.madeRed(nowBefore, nowAfter))
}

private fun Change.Relocated.relocatedForRedo(content: InkContent): Change.Relocated {
    val ids = before.ids
    val nowStrokes = content.strokes.filter { it.id in ids.strokes }
    val nowPictures = content.pictures.filter { it.id in ids.pictures }
    val picBefore = before.pictures.associateBy { it.id }
    val picAfter = after.pictures.associateBy { it.id }
    val afterPictures = nowPictures.map { it.withChanges(picBefore.getValue(it.id), picAfter.getValue(it.id)) }
    return Change.Relocated(
        InkPiece(nowStrokes, nowPictures),
        InkPiece(nowStrokes.withStrokeChanges(before.strokes, after.strokes), afterPictures),
    )
}

private fun List<Stroke>.withStrokeChanges(
    before: List<Stroke>,
    after: List<Stroke>,
): List<Stroke> {
    val beforeById = before.associateBy { it.id }
    val afterById = after.associateBy { it.id }
    return map { it.withChanges(beforeById.getValue(it.id), afterById.getValue(it.id)) }
}

private fun Stroke.withChanges(
    before: Stroke,
    after: Stroke,
): Stroke {
    val placed =
        if (before.pageId != after.pageId || before.points != after.points || before.widthPt != after.widthPt) {
            copy(pageId = after.pageId, points = after.points, widthPt = after.widthPt)
        } else {
            this
        }
    return if (before.colourArgb != after.colourArgb) placed.copy(colourArgb = after.colourArgb) else placed
}

private fun Picture.withChanges(
    before: Picture,
    after: Picture,
): Picture =
    if (before.pageId != after.pageId || before.frame != after.frame) {
        copy(
            pageId = after.pageId,
            left = after.left,
            top = after.top,
            widthPt = after.widthPt,
            heightPt = after.heightPt,
        )
    } else {
        this
    }

private val Picture.frame: PictureFrame get() = PictureFrame(left, top, widthPt, heightPt)
