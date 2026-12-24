package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.ScreenPoint

/**
 * Erases whole strokes along the path of each erasing pointer: the pen in eraser mode, or a finger
 * with Finger erase on. Each pointer erases only on the page it touched down on, and what one
 * gesture touches is erased as one undo step when it ends, or left as it was if it is cancelled.
 */
internal class StrokeEraser(
    private val ink: DocumentInk,
    private val placements: () -> List<PagePlacement>,
) {
    // Where each erasing pointer was last.
    private val erasers = mutableMapOf<Int, EraserAt>()

    private data class EraserAt(
        val pageId: PageId,
        val point: PagePoint,
    )

    fun start(
        pointerId: Int,
        page: PagePlacement,
        at: ScreenPoint,
    ) {
        val point = page.toPage(at)
        erasers[pointerId] = EraserAt(page.pageId, point)
        ink.eraser.along(page.pageId, point, point)
    }

    /** The pointer went through every point of [path], in order. Does nothing for one that isn't erasing. */
    fun extend(
        pointerId: Int,
        path: List<ScreenPoint>,
    ) {
        val from = erasers[pointerId] ?: return
        val page = placements().firstOrNull { it.pageId == from.pageId } ?: return
        var last = from.point
        for (point in path.map(page::toPage)) {
            ink.eraser.along(page.pageId, last, point)
            last = point
        }
        erasers[pointerId] = from.copy(point = last)
    }

    /** The pointer lifted, after going along [path]. */
    fun end(
        pointerId: Int,
        path: List<ScreenPoint>,
    ) {
        extend(pointerId, path)
        if (erasers.remove(pointerId) != null) ink.eraser.finish()
    }

    fun cancel(pointerId: Int) {
        if (erasers.remove(pointerId) != null) ink.eraser.cancel()
    }

    /**
     * Calls off every erase still going. [DocumentInk] keeps one erase at a time, so the pen
     * starting calls off a finger's first; otherwise the finger's cancel would undo the pen's too.
     */
    fun cancelAll() {
        if (erasers.isEmpty()) return
        erasers.clear()
        ink.eraser.cancel()
    }
}
