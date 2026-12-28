package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.ink.ColourRow
import com.rickphobia.ricknotes.ink.LASSO_MENU_GAP
import com.rickphobia.ricknotes.ink.ScreenBox
import com.rickphobia.ricknotes.ink.ScreenSize
import com.rickphobia.ricknotes.ink.lassoMenuSpot
import com.rickphobia.ricknotes.toolbar.ToolIcon
import kotlin.math.roundToInt

/** The menu beside the selection of [lasso], following it. Put it over the Question, filling its view. */
@Composable
internal fun QuestionLassoMenu(lasso: QuestionLasso) {
    if (lasso.selection == null) return
    Surface(
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 3.dp,
        shadowElevation = 3.dp,
        modifier =
            Modifier.layout { measurable, constraints ->
                val menu = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                layout(constraints.maxWidth, constraints.maxHeight) placeMenu@{
                    val box = lasso.selection?.box ?: return@placeMenu
                    val shown = lasso.page ?: return@placeMenu
                    val corner = shown.toScreen(PagePoint(box.left, box.top))
                    val far = shown.toScreen(PagePoint(box.right, box.bottom))
                    val screenBox = ScreenBox(corner.x, corner.y, far.x, far.y)
                    val spot =
                        lassoMenuSpot(
                            screenBox,
                            ScreenSize(menu.width.toFloat(), menu.height.toFloat()),
                            ScreenSize(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()),
                            LASSO_MENU_GAP.toPx(),
                        )
                    menu.place(spot.x.roundToInt(), spot.y.roundToInt())
                }
            },
    ) {
        Column {
            Row {
                val move = { lasso.placing = !lasso.placing }
                FilterChip(lasso.placing, move, { Text(stringResource(R.string.scratch_move)) })
                ToolIcon(R.drawable.ic_copy, stringResource(R.string.copy_ink), lasso::copy)
                ToolIcon(R.drawable.ic_cut, stringResource(R.string.cut_ink), lasso::cut)
                TextButton(onClick = lasso::delete) { Text(stringResource(R.string.delete_selection)) }
            }
            ColourRow(lasso::recolour)
        }
    }
}

private fun QuestionLasso.copy() {
    selection?.let { copier.copy(it.ids) }
}

// Let go of, so that the cut ink shows faint and Undo gives it up.
private fun QuestionLasso.cut() {
    val selected = selection ?: return
    clear()
    copier.cut(selected.ids)
}
