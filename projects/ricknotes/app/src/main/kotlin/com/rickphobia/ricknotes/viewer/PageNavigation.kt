package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.runtime.State
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.util.VelocityTracker
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.touch.TouchAction
import com.rickphobia.ricknotes.ink.TouchNavigation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Moves the page list the way the fingers on the ink layer say: one finger scrolls up and down (and
 * sideways when zoomed) and flings when let go, two fingers pinch-zoom about the point between them,
 * or only scroll while [zoomLocked]. [onHeld] gets where one finger is held still.
 */
internal class PageNavigation(
    private val position: ChapterPosition,
    private val screen: ViewportSize,
    private val scope: CoroutineScope,
    private val flingBehavior: FlingBehavior,
    private val zoomLocked: State<Boolean>,
    private val onHeld: (ScreenPoint) -> Boolean,
) : TouchNavigation {
    private val view = position.view
    private val listState = position.list
    private val velocity = VelocityTracker()
    private var travelled = Offset.Zero
    private var fling: Job? = null

    override fun stop() {
        fling?.cancel()
        fling = null
        velocity.resetTracking()
    }

    override fun scroll(action: TouchAction.Scroll) {
        position.moved()
        // The list scrolls forward as the finger moves up.
        listState.dispatchRawDelta(-action.dy)
        view.value = view.value.panBy(action.dx, screen.width.toFloat())
        travelled += Offset(action.dx, action.dy)
        velocity.addPosition(action.timeMs, travelled)
    }

    override fun pinch(action: TouchAction.Pinch) {
        position.moved()
        // A pinch ends in no fling, even if one finger carries on after the other lifts.
        velocity.resetTracking()
        val pinch =
            Pinch(
                focusX = action.focusX,
                focusY = action.focusY,
                offsetInFirstPage = listState.firstVisibleItemScrollOffset.toFloat(),
                zoomChange = action.zoomChange,
                moveX = action.moveX,
                moveY = action.moveY,
                viewportWidth = screen.width.toFloat(),
                zoomLocked = zoomLocked.value,
            )
        val step = view.value.pinch(pinch)
        view.value = step.view
        listState.dispatchRawDelta(step.scrollY)
    }

    override fun held(at: ScreenPoint) = onHeld(at)

    override fun nudge(dy: Float) {
        position.moved()
        listState.dispatchRawDelta(dy)
    }

    override fun scrollEnd() {
        val fingerVelocity = velocity.calculateVelocity().y
        velocity.resetTracking()
        fling = scope.launch { listState.scroll { with(flingBehavior) { performFling(-fingerVelocity) } } }
    }
}
