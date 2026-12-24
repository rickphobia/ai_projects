package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.PopupProperties
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import kotlin.math.roundToInt

/** Paste where a finger is held. */
internal class HeldPaste {
    private var pressed by mutableStateOf<ScreenPoint?>(null)

    fun offerAt(point: ScreenPoint) {
        pressed = point
    }

    /**
     * Touches beside the menu still reach the page, so a hand resting there never costs the pen a
     * stroke. Put it over the page, filling its view. [paste] gets where the finger was held.
     */
    @Composable
    fun Menu(paste: (ScreenPoint) -> Unit) {
        val point = pressed ?: return
        Box(Modifier.offset { IntOffset(point.x.roundToInt(), point.y.roundToInt()) }) {
            DropdownMenu(
                expanded = true,
                onDismissRequest = { pressed = null },
                properties = PopupProperties(focusable = false),
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.paste)) },
                    onClick = {
                        pressed = null
                        paste(point)
                    },
                )
            }
        }
    }
}
