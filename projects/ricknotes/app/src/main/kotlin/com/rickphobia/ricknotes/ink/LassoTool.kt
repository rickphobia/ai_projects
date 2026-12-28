package com.rickphobia.ricknotes.ink

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.resizedPicture
import com.rickphobia.ricknotes.core.session.InkLanding
import com.rickphobia.ricknotes.core.session.PageOffset
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.StrokeEdit
import com.rickphobia.ricknotes.core.session.StrokeResize
import com.rickphobia.ricknotes.core.session.boundsOf
import com.rickphobia.ricknotes.core.session.picturesInLoop
import com.rickphobia.ricknotes.core.session.strokesInLoop
import com.rickphobia.ricknotes.logging.AppLog

// A loop narrower or shorter than this, in PDF points, is a slip of the pen, not a selection.
private const val MIN_LOOP_SIZE_PT = 4f

/** What the pen is doing with the selection it grabbed. */
private enum class Grab { MOVE, RESIZE }

/**
 * The Lasso on one open Document. The pen draws a loop round strokes (and any Pictures it encloses)
 * to select them, or taps a Picture to select it, then drags the selection across or along pages;
 * its corner resizes it, [recolour] recolours its strokes and [delete] removes it. With [placing]
 * on, the next pen down on any page puts the selection's middle there. Each of these changes is one
 * undo step in [ink]. Call on the main thread.
 */
internal class LassoTool(
    private val ink: DocumentInk,
) {
    var loop by mutableStateOf<LassoLoop?>(null)
        private set
    var selection by mutableStateOf<LassoSelection?>(null)
        private set

    /** Move is on: the next pen down on any page puts the selection's middle there. */
    var placing by mutableStateOf(false)

    /** Strokes caught when the pen grabs, for drawing while carried onto another page. */
    var carried: List<DrawnStroke> = emptyList()
        private set

    /** Pictures caught when the pen grabs, for drawing while carried onto another page. */
    var carriedPictures: List<Picture> = emptyList()
        private set

    /** True while the pen is dragging a selection (not drawing a loop or resizing). */
    val isMoving: Boolean get() = grabbedAt != null && grab == Grab.MOVE

    // Where the pen grabbed the selection and what for, while it is dragging it.
    private var grabbedAt: PagePoint? = null
    private var grab = Grab.MOVE
    private var wasPlacing = false
    private var grabbedBox = PageRect(0f, 0f, 0f, 0f)
    private var grabOffset = NOT_MOVED
    private var strokeResize: StrokeResize? = null

    /** The pen went down at [point] on [page], on a screen of [density] pixels per dp. */
    fun down(
        page: PagePlacement,
        point: PagePoint,
        density: Float,
    ) {
        val selected = selection
        val how =
            when {
                selected == null -> null
                placing && selected.holdsSomething -> Grab.MOVE
                selected.cornerAt(page, point, density) -> Grab.RESIZE
                selected.grabbedAt(page, point, density) -> Grab.MOVE
                else -> null
            }
        if (how != null) {
            val picked = checkNotNull(selected)
            wasPlacing = placing
            placing = false
            grabbedAt = point
            grab = how
            strokeResize = if (how == Grab.RESIZE) ink.resizeOf(picked.ids, page) else null
            if (how == Grab.MOVE) {
                carried = ink.on(picked.pageId).filter { it.stroke.id in picked.ids }
                carriedPictures = ink.picturesOn(picked.pageId).filter { it.id in picked.movedPictures }
                val boxes = listOfNotNull(boundsOf(carried.map { it.stroke })) + carriedPictures.map { it.rect() }
                grabbedBox = boxes.reduceOrNull(PageRect::union) ?: picked.bounds
                val centre =
                    PagePoint(
                        (grabbedBox.left + grabbedBox.right) / 2,
                        (grabbedBox.top + grabbedBox.bottom) / 2,
                    )
                grabOffset = if (wasPlacing) NOT_MOVED else PageOffset(point.x - centre.x, point.y - centre.y)
                if (wasPlacing) moveTo(page, point)
            }
            return
        }
        selection = null
        placing = false
        wasPlacing = false
        loop = LassoLoop(page.pageId).apply { points.add(point) }
    }

    /**
     * The pen moved to [point] on [page] by way of [passed]. [passed] are part of a loop; a drag or
     * resize only follows the newest point. For a move, [page] is the page under the pen (or the
     * nearest page); the source page may be scrolled out of sight or in another Chapter.
     */
    fun moveTo(
        page: PagePlacement,
        point: PagePoint,
        passed: List<PagePoint> = emptyList(),
    ) {
        loop?.points?.addAll(passed + point)
        val from = grabbedAt ?: return
        val selected = selection ?: return
        val strokes = strokeResize
        selection =
            when {
                strokes != null -> {
                    strokes.draggedBy(PageOffset(point.x - from.x, point.y - from.y)).let { selected.copy(resize = it) }
                }

                grab == Grab.RESIZE -> {
                    selected.copy(
                        resized = resizedPicture(selected.bounds.frame(), point, page.widthPt, page.heightPt).rect(),
                    )
                }

                page.pageId != selected.pageId || wasPlacing -> {
                    val scale = InkLanding.fitScale(grabbedBox, page.widthPt, page.heightPt)
                    val middle = PagePoint(point.x - grabOffset.dx * scale, point.y - grabOffset.dy * scale)
                    val landing = InkLanding.of(page.pageId, grabbedBox, middle, page.widthPt, page.heightPt)
                    selected.copy(drag = NOT_MOVED, landing = landing)
                }

                else -> {
                    val wanted = PageOffset(point.x - from.x, point.y - from.y)
                    selected.copy(drag = grabbedBox.keepOnPage(wanted, page.widthPt, page.heightPt), landing = null)
                }
            }
    }

    /** The pen came up: a loop selects what it went round, a tap a Picture, and a drag moves or resizes. */
    fun up() {
        loop?.let(::select)
        loop = null
        if (grabbedAt == null) return
        val dragged = endDrag() ?: return
        val picture = dragged.picture
        if (picture != null && dragged.resized != null) {
            selection = ink.dropPicture(dragged, picture)
        } else {
            dropSelection(dragged)
        }
    }

    /** The gesture was cancelled: no new selection, and a dragged one goes back (with Move on if it was). */
    fun cancel() {
        val restoreMove = wasPlacing
        endDrag()
        placing = restoreMove
        selection = selection?.copy(drag = NOT_MOVED, resized = null, resize = null, landing = null)
    }

    /** Gives every selected stroke [colour], as one undo step, and keeps them selected. */
    fun recolour(colour: PenColour) {
        val selected = selection ?: return
        if (ink.edit(selected.ids, StrokeEdit.Recolour(colour))) {
            AppLog.d("Lasso made ${selected.ids.size} strokes $colour")
        }
    }

    /** Deletes the selected strokes or Picture, as one undo step. */
    fun delete() {
        val selected = selection?.takeIf { it.holdsSomething } ?: return
        selection = null
        val picture = selected.picture
        if (picture != null) {
            ink.deletePicture(picture)
            AppLog.d("Lasso deleted Picture ${picture.value}")
        } else {
            ink.delete(selected.ids)
            AppLog.d("Lasso deleted ${selected.ids.size} strokes")
        }
    }

    /**
     * Lets go of the selection and any loop, and turns Move off, for when the strokes change under it
     * or the tool changes. With [selecting], selects that instead: a shared image and pasted ink are
     * placed this way, ready to move.
     */
    fun clear(selecting: LassoSelection? = null) {
        endDrag()
        placing = false
        selection = selecting
    }

    private fun endDrag(): LassoSelection? {
        loop = null
        grabbedAt = null
        strokeResize = null
        wasPlacing = false
        carried = emptyList()
        carriedPictures = emptyList()
        return selection
    }

    private fun select(drawn: LassoLoop) {
        val points = drawn.points.toList()
        val loopBounds = boundsOfLoop(points)
        if (!loopBounds.isBigEnough()) {
            // A tap, not a loop: the top Picture under it, if any. A loop never selects only Pictures.
            selection =
                ink.picturesOn(drawn.pageId).lastOrNull { points.first() in it.rect() }?.let {
                    AppLog.d("Lasso selected Picture ${it.id.value} on page ${drawn.pageId.value}")
                    it.selection()
                }
            if (selection != null) return
        }
        val inside = strokesInLoop(ink.on(drawn.pageId).map { it.stroke }, drawn.pageId, points)
        val bounds = boundsOf(inside) ?: loopBounds.takeIf { it.isBigEnough() }
        val pictures = picturesInLoop(ink.picturesOn(drawn.pageId), drawn.pageId, points).map { it.id }.toSet()
        selection =
            bounds?.let {
                LassoSelection(drawn.pageId, inside.map { it.id }.toSet(), it, loopBounds, pictures = pictures)
            }
        AppLog.d("Lasso selected ${inside.size} strokes round ${pictures.size} Pictures on page ${drawn.pageId.value}")
    }

    private fun dropSelection(dragged: LassoSelection) {
        val move = dragged.moveLanding
        val edit = dragged.strokeEdit
        selection =
            when {
                move != null && ink.side.move(dragged.ids, dragged.movedPictures, move) -> {
                    ink.catchUp()
                    AppLog.d(
                        "Lasso moved ${dragged.ids.size} strokes and ${dragged.movedPictures.size} Pictures " +
                            "to ${move.pageId.value}",
                    )
                    dragged.landed(move, grabbedBox)
                }

                move != null -> {
                    AppLog.w("Lasso move dropped but its page or content is gone")
                    null
                }

                edit != null && !ink.edit(dragged.ids, edit) -> {
                    AppLog.w("Lasso drag dropped but none of its ${dragged.ids.size} strokes are here any more")
                    null
                }

                else -> {
                    if (edit != null) AppLog.d("Lasso changed ${dragged.ids.size} strokes: $edit")
                    dragged.settled()
                }
            }
    }
}

private fun DocumentInk.dropPicture(
    dragged: LassoSelection,
    picture: PictureId,
): LassoSelection? {
    val now = dragged.shown
    if (now == dragged.bounds) return dragged
    // False only when nothing changed or the Picture is gone; either way the selection follows the session.
    reframe(picture, now.frame())
    AppLog.d("Lasso resized Picture ${picture.value} to $now")
    return picturesOn(dragged.pageId)
        .firstOrNull { it.id == picture }
        ?.let { dragged.copy(bounds = it.rect(), loopBounds = it.rect(), drag = NOT_MOVED, resized = null) }
}

// Null for a Picture, which resizes by its own rule.
private fun DocumentInk.resizeOf(
    ids: Set<StrokeId>,
    page: PagePlacement,
): StrokeResize? {
    val strokes = on(page.pageId).map { it.stroke }.filter { it.id in ids }
    return if (strokes.isEmpty()) null else StrokeResize(strokes, page.widthPt, page.heightPt)
}

// A loop always has its first point, where the pen went down.
private fun boundsOfLoop(points: List<PagePoint>) =
    PageRect(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x }, points.maxOf { it.y })

private fun PageRect.isBigEnough() = right - left >= MIN_LOOP_SIZE_PT && bottom - top >= MIN_LOOP_SIZE_PT
