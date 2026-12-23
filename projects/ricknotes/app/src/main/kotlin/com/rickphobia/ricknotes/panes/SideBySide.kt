package com.rickphobia.ricknotes.panes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.rickphobia.ricknotes.viewer.PenNearby
import com.rickphobia.ricknotes.viewer.fingersOnly

/**
 * [left] and [right] with a bar between them that a finger drags to share out the width, and
 * double-taps to make them equal. One of them has it all while the other is null.
 */
@Composable
internal fun SideBySide(
    share: SideShare<*>,
    left: (@Composable () -> Unit)?,
    right: (@Composable () -> Unit)?,
) {
    val pen = remember { PenNearby(PenNearby.PUT_AWAY_MS) }
    BoxWithConstraints(Modifier.fillMaxSize().then(pen.modifier)) {
        val widthDp = maxWidth.value
        val widthPx = constraints.maxWidth
        val leftShare =
            when {
                right == null -> 1f
                left == null -> 0f
                else -> share.on(widthDp)
            }
        Row(Modifier.fillMaxSize()) {
            if (left != null) Box(Modifier.weight(leftShare).fillMaxHeight()) { left() }
            if (left != null && right != null) {
                val actions =
                    DividerActions(
                        drag = { share.drag(it / widthPx, widthDp) },
                        dragEnded = share::dragEnded,
                        doubleTap = share::makeEqual,
                    )
                PaneDivider(sideBySide = true, actions, Modifier.fingersOnly(pen), grip = true)
            }
            if (right != null) Box(Modifier.weight(1 - leftShare).fillMaxHeight()) { right() }
        }
    }
}
