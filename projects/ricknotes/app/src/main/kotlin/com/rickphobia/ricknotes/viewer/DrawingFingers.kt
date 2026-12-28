package com.rickphobia.ricknotes.viewer

import android.view.MotionEvent
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Hands the drawing that [view] gives the finger on it, and leaves one that scrolls to the panel round it.
 * Only the first finger counts. It works the same whether the pen beside it came down before or after.
 */
internal fun Modifier.fingersOf(view: () -> DrawingPointerTarget?): Modifier =
    pointerInput(Unit) {
        val touch = DrawingTouch(viewConfiguration.touchSlop)
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.isConsumed) return@awaitEachGesture
            val page = view() ?: return@awaitEachGesture
            follow(down, page, touch)
        }
    }

private suspend fun AwaitPointerEventScope.follow(
    down: PointerInputChange,
    page: DrawingPointerTarget,
    touch: DrawingTouch,
) {
    val send = { action: Int, at: PointerInputChange ->
        page.finger(action, down.uptimeMillis, at.uptimeMillis, at.position.x, at.position.y)
    }
    val id = touch.down(down.position.x, down.position.y)
    page.askMayScroll(down.position.x, down.position.y) { touch.answered(id, it) }
    send(MotionEvent.ACTION_DOWN, down)
    var last = down
    var lifted = false
    try {
        while (!lifted) {
            // Something else can take it, such as a list still rolling that the finger stopped.
            val now = awaitPointerEvent().changes.firstOrNull { it.id == down.id && !it.isConsumed }
            now?.let { touch.moved(it.position.x, it.position.y) }
            if (now == null || touch.owner == DrawingTouch.Owner.PANEL) break
            now.consume()
            last = now
            lifted = now.changedToUpIgnoreConsumed()
            send(if (lifted) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE, now)
        }
    } finally {
        if (!lifted) send(MotionEvent.ACTION_CANCEL, last)
    }
}
