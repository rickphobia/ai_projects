package com.rickphobia.ricknotes.viewer

import android.view.ViewConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext

/** Compose hit-tests the wheel and converts AXIS_VSCROLL to positive-down scroll units. */
@Composable
internal fun Modifier.mouseWheel(scrollBy: (Float) -> Unit): Modifier {
    val factor = ViewConfiguration.get(LocalContext.current).scaledVerticalScrollFactor
    val scroll = rememberUpdatedState(scrollBy)
    return pointerInput(factor) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Scroll) continue
                for (change in event.changes) {
                    val delta = change.scrollDelta.y
                    if (delta != 0f) {
                        scroll.value(delta * factor)
                        change.consume()
                    }
                }
            }
        }
    }
}
