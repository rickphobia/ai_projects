package com.rickphobia.ricknotes.viewer

import android.view.ViewConfiguration
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

/**
 * Hands [scrollBy] the pixels to move down for each turn of the wheel over this element, negative
 * for up, and where the pointer is. A notch moves the step Android sets for its own lists, so the
 * wheel feels the same here as in other apps.
 *
 * [taken] keeps the turn from what this is on, which would scroll by it too. Not on a page the pen writes on: Compose
 * sends an Android View nothing more once it sees an event of its own taken, and the pen's next stroke would be lost.
 */
@Composable
internal fun Modifier.mouseWheel(
    taken: Boolean = true,
    scrollBy: (Float, Offset) -> Unit,
): Modifier {
    val step = ViewConfiguration.get(LocalContext.current).scaledVerticalScrollFactor
    val scroll = rememberUpdatedState(scrollBy)
    return pointerInput(step, taken) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Scroll) continue
                for (change in event.changes) {
                    // The first turn after the pointer jumps elsewhere still reaches where it was.
                    if (change.isOutOfBounds(size, Size.Zero)) continue
                    // Compose already turned Android's positive-is-up axis over.
                    val notches = change.scrollDelta.y
                    if (notches != 0f) {
                        scroll.value(notches * step, change.position)
                        if (taken) change.consume()
                    }
                }
            }
        }
    }
}

/** Scrolls [list] with the wheel, first stopping a fling the way a finger put down does; [onMove] hears of it. */
@Composable
internal fun Modifier.mouseWheel(
    list: LazyListState,
    taken: Boolean = true,
    onMove: () -> Unit = {},
): Modifier {
    val scope = rememberCoroutineScope()
    return mouseWheel(taken) { pixels, _ ->
        onMove()
        scope.launch { list.scroll(MutatePriority.UserInput) { scrollBy(pixels) } }
    }
}
