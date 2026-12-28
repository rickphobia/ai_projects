package com.rickphobia.ricknotes.ink

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.resizedPicture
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
 * The Lasso on one open Document. The pen draws a loop round strokes to select them, or taps a
 * Picture to select it, then drags the selection to move it on its page; its corner resizes it,
 * [recolour] recolours its strokes and [delete] removes it. A pen down outside the selection cancels
 * it and starts a new loop. Each of these changes is one undo step in [ink]. Call on the main thread.
 */
internal class LassoTool(
    private val ink: DocumentInk,
) {
    var loop by mutableStateOf<LassoLoop?>(null)
        private set
    var selection by mutableStateOf<LassoSelection?>(null)
        private set

    // Where the pen grabbed the selection and what for, while it is dragging it.
    private var grabbedAt: PagePoint? = null
    private var grab = Grab.MOVE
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
                selected.cornerAt(page, point, density) -> Grab.RESIZE
                selected.grabbedAt(page, point, density) -> Grab.MOVE
                else -> null
            }
        if (how != null) {
            grabbedAt = point
            grab = how
            strokeResize = if (how == Grab.RESIZE) ink.resizeOf(checkNotNull(selected).ids, page) else null
            return
        }
        selection = null
        loop = LassoLoop(page.pageId).apply { points.add(point) }
    }

    /**
     * The pen moved to [point] on [page], the page it went down on, by way of [passed]. Those are part
     * of a loop; a drag only follows the newest point.
     */
    fun moveTo(
        page: PagePlacement,
        point: PagePoint,
        passed: List<PagePoint> = emptyList(),
    ) {
        loop?.points?.addAll(passed + point)
        val from = grabbedAt ?: return
        val selected = selection ?: return
        val wanted = PageOffset(point.x - from.x, point.y - from.y)
        val strokes = strokeResize
        selection =
            when {
                strokes != null -> {
                    selected.copy(resize = strokes.draggedBy(wanted))
                }

                grab == Grab.MOVE -> {
                    selected.copy(drag = selected.bounds.keepOnPage(wanted, page.widthPt, page.heightPt))
                }

                else -> {
                    selected.copy(
                        resized = resizedPicture(selected.bounds.frame(), point, page.widthPt, page.heightPt).rect(),
                    )
                }
            }
    }

    /** The pen came up: a loop selects what it went round, a tap a Picture, and a drag moves or resizes. */
    fun up() {
        loop?.let(::select)
        loop = null
        if (grabbedAt != null) {
            grabbedAt = null
            val dragged = selection ?: return
            dragged.picture?.let { dropPicture(dragged, it) } ?: dropStrokes(dragged)
        }
    }

    /** The gesture was cancelled: no new selection, and a dragged one goes back where it was. */
    fun cancel() {
        loop = null
        grabbedAt = null
        selection = selection?.copy(drag = NOT_MOVED, resized = null, resize = null)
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
     * Lets go of the selection and any loop, for when the strokes change under it or the tool changes.
     * With [selecting], selects that instead, as a tap or a loop would: a shared image and pasted ink
     * are placed this way, ready to move.
     */
    fun clear(selecting: LassoSelection? = null) {
        loop = null
        grabbedAt = null
        selection = selecting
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

    private fun dropStrokes(dragged: LassoSelection) {
        val edit = dragged.strokeEdit
        if (edit != null && !ink.edit(dragged.ids, edit)) {
            AppLog.w("Lasso drag dropped but none of its ${dragged.ids.size} strokes are here any more")
            selection = null
            return
        }
        selection = dragged.settled()
        if (edit != null) AppLog.d("Lasso changed ${dragged.ids.size} strokes: $edit")
    }

    private fun dropPicture(
        dragged: LassoSelection,
        picture: PictureId,
    ) {
        val now = dragged.shown
        if (now == dragged.bounds) return
        // False only when nothing changed or the Picture is gone; either way the selection follows the session.
        ink.reframe(picture, now.frame())
        val saved = ink.picturesOn(dragged.pageId).firstOrNull { it.id == picture }
        selection =
            saved?.let { dragged.copy(bounds = it.rect(), loopBounds = it.rect(), drag = NOT_MOVED, resized = null) }
        AppLog.d("Lasso moved or resized Picture ${picture.value} to $now")
    }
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
