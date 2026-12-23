package com.rickphobia.ricknotes.panes

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

// The line is thin; the strip around it is wide enough to catch a finger or the pen.
private val HANDLE_SIZE = 16.dp

// With a grip there is something to aim a finger at.
private val GRIP_STRIP_SIZE = 24.dp
private val GRIP_WIDTH = 6.dp
private val GRIP_LENGTH = 56.dp

/** What dragging and double-tapping the divider do. [drag] gets each move in pixels. */
internal class DividerActions(
    val drag: (Float) -> Unit,
    val dragEnded: () -> Unit,
    val doubleTap: () -> Unit,
)

/**
 * The divider between two Panes: an upright line when they are [sideBySide], a flat one otherwise.
 * [grip] marks where to hold it.
 */
@Composable
internal fun PaneDivider(
    sideBySide: Boolean,
    actions: DividerActions,
    modifier: Modifier = Modifier,
    grip: Boolean = false,
) {
    // A gesture must act on the width and Layout as they are now, not as they were when it was first set up.
    val current by rememberUpdatedState(actions)
    val strip = if (grip) GRIP_STRIP_SIZE else HANDLE_SIZE
    val size =
        if (sideBySide) {
            Modifier.fillMaxHeight().width(strip)
        } else {
            Modifier.fillMaxWidth().height(strip)
        }
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .then(size)
                .pointerInput(sideBySide) {
                    val onDrag = { change: PointerInputChange, amount: Float ->
                        change.consume()
                        current.drag(amount)
                    }
                    if (sideBySide) {
                        detectHorizontalDragGestures(
                            onDragEnd = { current.dragEnded() },
                            onDragCancel = { current.dragEnded() },
                            onHorizontalDrag = onDrag,
                        )
                    } else {
                        detectVerticalDragGestures(
                            onDragEnd = { current.dragEnded() },
                            onDragCancel = { current.dragEnded() },
                            onVerticalDrag = onDrag,
                        )
                    }
                }.pointerInput(Unit) { detectTapGestures(onDoubleTap = { current.doubleTap() }) },
    ) {
        if (sideBySide) VerticalDivider() else HorizontalDivider()
        if (grip) {
            val pill = if (sideBySide) DpSize(GRIP_WIDTH, GRIP_LENGTH) else DpSize(GRIP_LENGTH, GRIP_WIDTH)
            Box(Modifier.size(pill).background(MaterialTheme.colorScheme.outline, CircleShape))
        }
    }
}
