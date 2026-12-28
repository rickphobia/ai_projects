package com.rickphobia.ricknotes.ink

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.toolbar.PenSwatch
import com.rickphobia.ricknotes.toolbar.ToolIcon
import com.rickphobia.ricknotes.toolbar.penName
import kotlin.math.roundToInt

private val COLOUR = 24.dp
private val CHIP_START = 8.dp
private val HINT_PADDING = 8.dp
private val TOP_CENTRE_MARGIN = 12.dp

/** One thing the Lasso menu can do with the selection. */
internal data class LassoAction(
    @DrawableRes val icon: Int,
    val label: String,
    val onClick: () -> Unit,
)

/**
 * The menu of Move, [actions], and of colours for strokes, floating beside the Lasso selection of
 * [ink] while there is one on a page in [placements]. It follows the selection while it is dragged
 * and stays wholly on screen. While Move is on, it shows only Move and a hint, at the top centre
 * when the selection is out of sight. Put it over the pages, filling the screen.
 */
@Composable
internal fun LassoMenu(
    ink: DocumentInk,
    placements: () -> List<PagePlacement>,
    actions: List<LassoAction>,
) {
    val selection = ink.lasso.selection ?: return
    val canMove = !ink.readOnly && selection.holdsSomething
    val placing = canMove && ink.lasso.placing
    Surface(
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 3.dp,
        shadowElevation = 3.dp,
        modifier =
            Modifier.layout { measurable, constraints ->
                val menu = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                val screen = ScreenSize(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
                val menuSize = ScreenSize(menu.width.toFloat(), menu.height.toFloat())
                layout(constraints.maxWidth, constraints.maxHeight) {
                    // Read while placing, so a drag or scroll moves the menu without recomposing it.
                    val box = ink.lasso.selection?.let { selected -> onScreen(selected, placements()) }
                    val spot = menuSpot(box, placing, menuSize, screen)
                    spot?.let { menu.place(it.x.roundToInt(), it.y.roundToInt()) }
                }
            },
    ) {
        if (placing) {
            MoveHintRow { ink.lasso.placing = false }
        } else {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canMove) MoveChip(selected = false) { ink.lasso.placing = true }
                    actions.forEach { ToolIcon(it.icon, it.label, it.onClick) }
                }
                if (selection.ids.isNotEmpty()) ColourRow(ink.lasso::recolour)
            }
        }
    }
}

@Composable
private fun MoveChip(
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(stringResource(R.string.scratch_move)) },
        modifier = Modifier.padding(start = CHIP_START),
    )
}

@Composable
private fun MoveHintRow(onDone: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = HINT_PADDING)) {
        MoveChip(selected = true, onClick = onDone)
        Text(
            text = stringResource(R.string.lasso_move_hint),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = HINT_PADDING),
        )
    }
}

/** The pen colours the selected strokes can take. */
@Composable
internal fun ColourRow(onPick: (PenColour) -> Unit) {
    Row {
        PenColour.entries.forEach { colour ->
            val label = stringResource(R.string.recolour, penName(colour))
            IconButton(onClick = { onPick(colour) }, modifier = Modifier.semantics { contentDescription = label }) {
                PenSwatch(colour, COLOUR)
            }
        }
    }
}

/** Where the menu goes on [screen] for [box], or null when its page is out of sight. */
private fun Density.menuSpot(
    box: ScreenBox?,
    placing: Boolean,
    menuSize: ScreenSize,
    screen: ScreenSize,
): MenuSpot? =
    when {
        box != null && (!placing || inSight(box, screen)) -> lassoMenuSpot(box, menuSize, screen, LASSO_MENU_GAP.toPx())
        placing -> topCentreSpot(menuSize, screen, TOP_CENTRE_MARGIN.toPx())
        else -> null
    }

/** Where [selection]'s box is on screen, or null when its shown page is scrolled out of sight. */
private fun onScreen(
    selection: LassoSelection,
    placements: List<PagePlacement>,
): ScreenBox? {
    val page = placements.firstOrNull { it.pageId == selection.shownOn } ?: return null
    val box = selection.box
    val topLeft = page.toScreen(PagePoint(box.left, box.top))
    val bottomRight = page.toScreen(PagePoint(box.right, box.bottom))
    return ScreenBox(topLeft.x, topLeft.y, bottomRight.x, bottomRight.y)
}
