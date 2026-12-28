package com.rickphobia.ricknotes.ink

import android.view.MotionEvent
import android.view.View
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.scratch.circleBox
import com.rickphobia.ricknotes.core.touch.TouchAction
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.viewer.AskCircling
import com.rickphobia.ricknotes.viewer.AskTarget
import com.rickphobia.ricknotes.viewer.CircleAsk

/**
 * Handles pen circling for Ask on Document pages, keeping [DocumentTouch] free of Ask's loop rules.
 * Reads [ask] on every event so a Pane whose pad isn't held writes as always while the other circles.
 */
internal class PageCircling(
    private val ink: DocumentInk,
    private val placements: () -> List<PagePlacement>,
    private val ask: () -> AskCircling<PageId>?,
) {
    // Keeps the page and CircleAsk from pen-down so a scroll or state change mid-stroke finishes cleanly.
    private class StartedAsk(
        val page: PagePlacement,
        val state: CircleAsk,
    )

    private val pointers = mutableMapOf<Int, StartedAsk>()

    val isActive: Boolean get() = ask()?.isActive == true

    fun owns(pointerId: Int): Boolean = pointerId in pointers

    /** Turns circling off on a clean finger tap when this Pane can circle. */
    fun tap(): Boolean {
        val current = ask()?.takeIf { it.isActive } ?: return false
        current.state.turnOff()
        return true
    }

    fun start(
        view: View,
        event: MotionEvent,
        action: TouchAction.StartStroke,
        page: PagePlacement?,
    ) {
        val current = ask()?.takeIf { it.isActive } ?: return
        // Circling works on a read-only Document and on a page with no ink.
        if (page == null) {
            AppLog.d("pen down outside any page; Ask circling stays on")
            return
        }
        ink.lasso.clear()
        val at = page.toPage(ScreenPoint(action.x, action.y))
        if (pointers.isEmpty() && current.state.down(AskTarget.Page(page.pageId), at)) {
            pointers[action.pointerId] = StartedAsk(page, current.state)
            view.askUnbuffered(event)
        }
    }

    fun extend(
        view: View,
        event: MotionEvent,
        pointerId: Int,
    ) {
        view.askUnbuffered(event)
        move(event, pointerId)
    }

    fun end(
        event: MotionEvent,
        pointerId: Int,
    ) {
        move(event, pointerId)
        val started = pointers.remove(pointerId) ?: return
        started.state.up { _, points, liftedMs ->
            val box = circleBox(points, started.page.widthPt, started.page.heightPt) ?: return@up null
            ask()?.takeIf { it.enabled() }?.freeze?.invoke(started.page.pageId, box, liftedMs)
        }
    }

    fun cancel(pointerId: Int) {
        val started = pointers.remove(pointerId) ?: return
        started.state.cancel()
    }

    private fun move(
        event: MotionEvent,
        pointerId: Int,
    ) {
        val started = pointers[pointerId] ?: return
        val page = placements().firstOrNull { it.pageId == started.page.pageId } ?: started.page
        val path = event.pathOf(pointerId).map(page::toPage)
        started.state.moveTo(AskTarget.Page(started.page.pageId), path.last(), passed = path.dropLast(1))
    }
}
