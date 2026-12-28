package com.rickphobia.deskwidget

import android.graphics.Rect
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box as Stack

private val widest = 300.dp
private val margin = 8.dp
private val gap = 6.dp

/** Puts the box beside [anchor], the tapped place on the screen, and closes on a tap outside it. */
@Composable
fun Frame(
    anchor: Rect?,
    close: () -> Unit,
    box: @Composable () -> Unit,
) {
    val view = LocalView.current
    // With the keyboard: the box moves above it.
    val insets = WindowInsets.safeDrawing
    Layout(
        content = {
            // The box takes its own taps, also between its buttons, so they don't close it.
            Stack(Modifier.pointerInput(Unit) { detectTapGestures {} }) { box() }
        },
        modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { close() } },
    ) { parts, limits ->
        val side = margin.roundToPx()
        val room =
            Edges(
                insets.getLeft(this, layoutDirection) + side,
                insets.getTop(this) + side,
                limits.maxWidth - insets.getRight(this, layoutDirection) - side,
                limits.maxHeight - insets.getBottom(this) - side,
            )
        val width = minOf(widest.roundToPx(), room.right - room.left).coerceAtLeast(0)
        val height = (room.bottom - room.top).coerceAtLeast(0)
        val part = parts.single().measure(Constraints(width, width, 0, height))
        // The tapped place counts from the screen's corner, the box from this window's.
        val window = IntArray(2).also(view::getLocationOnScreen)
        val place =
            anchor?.let {
                Edges(it.left - window[0], it.top - window[1], it.right - window[0], it.bottom - window[1])
            }
        val spot = place(place, room, part.width, part.height, gap.roundToPx())
        layout(limits.maxWidth, limits.maxHeight) { part.place(spot.x, spot.y) }
    }
}
