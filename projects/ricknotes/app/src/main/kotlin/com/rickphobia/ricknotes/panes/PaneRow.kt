package com.rickphobia.ricknotes.panes

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/** Gives a Pane in a [PaneRow] this [share] of the length the dividers leave. */
internal fun Modifier.paneShare(share: Float) = layoutId(share)

/**
 * The Panes in [content] one after another: across the screen when [sideBySide], down it otherwise. What has no
 * [paneShare], a divider, gets the length it asks for.
 *
 * One layout for both, and not a Row or a Column: Compose would make every Tab anew when the tablet turns, which ends
 * its session and with it the undo history.
 */
@Composable
internal fun PaneRow(
    sideBySide: Boolean,
    modifier: Modifier,
    content: @Composable () -> Unit,
) = Layout(content, modifier) { measurables, constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val length = if (sideBySide) width else height
    val placeables = arrayOfNulls<Placeable>(measurables.size)
    var left = length
    measurables.forEachIndexed { index, measurable ->
        if (measurable.layoutId !is Float) {
            val divider = measurable.measure(Constraints(maxWidth = width, maxHeight = height))
            placeables[index] = divider
            left -= if (sideBySide) divider.width else divider.height
        }
    }
    val panes = measurables.indices.filter { measurables[it].layoutId is Float }
    val sizes = paneSizes(panes.map { measurables[it].layoutId as Float }, left.coerceAtLeast(0))
    panes.zip(sizes).forEach { (index, size) ->
        val fixed = if (sideBySide) Constraints.fixed(size, height) else Constraints.fixed(width, size)
        placeables[index] = measurables[index].measure(fixed)
    }
    layout(width, height) {
        var at = 0
        for (placeable in placeables.filterNotNull()) {
            if (sideBySide) placeable.placeRelative(at, 0) else placeable.placeRelative(0, at)
            at += if (sideBySide) placeable.width else placeable.height
        }
    }
}

/** [length] in whole pixels by [shares]. The last Pane gets what is left, so they fill it exactly. */
internal fun paneSizes(
    shares: List<Float>,
    length: Int,
): List<Int> {
    val before = shares.dropLast(1).map { (length * it).roundToInt() }
    return before + (length - before.sum())
}
