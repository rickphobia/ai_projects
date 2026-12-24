package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.toolbar.MenuOverPage
import kotlinx.coroutines.delay

private const val LOOK_AGAIN_MS = 100L

/**
 * The buttons under a writing side: [left], then Next at the right end, where it stays in a narrow
 * panel. A palm resting there while the [pen] writes above presses nothing.
 */
@Composable
internal fun WritingRow(
    pen: PenNearby,
    next: @Composable () -> Unit,
    left: @Composable () -> Unit,
) = Row(
    Modifier.fillMaxWidth().palmsOff(pen).padding(horizontal = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) { left() }
    next()
}

/**
 * Goes on at once, or asks first about unsent writing on the page [shown]. [passed] runs when it went
 * on without sending that page.
 */
@Composable
internal fun NextButton(
    state: NextState,
    shown: Int?,
    passed: () -> Unit = {},
) {
    var asking by remember(state, shown) { mutableStateOf(false) }
    val taps = state.taps
    val off by produceState(taps.isOff, taps, taps.count) {
        while (taps.isOff) {
            value = true
            delay(LOOK_AGAIN_MS)
        }
        value = false
    }
    Box {
        Button(
            onClick = {
                if (state.asksFirst()) {
                    asking = true
                } else if (state.goOn()) {
                    passed()
                }
            },
            enabled = state.isReady && !off,
        ) { Text(stringResource(R.string.next)) }
        MenuOverPage(expanded = asking, onDismissRequest = { asking = false }) {
            confidenceLabels.forEach { (choice, label) ->
                DropdownMenuItem({ Text(sendFirstLabel(choice, label)) }, {
                    asking = false
                    state.sendFirst(choice)
                })
            }
            HorizontalDivider()
            DropdownMenuItem({ Text(stringResource(R.string.next_skip)) }, {
                asking = false
                if (state.skip()) passed()
            })
        }
    }
}

@Composable
private fun sendFirstLabel(
    choice: ScratchSend,
    label: Int,
): String {
    val percent = choice.confidence ?: return stringResource(R.string.next_send_plain)
    return stringResource(R.string.next_send_first, stringResource(label, percent))
}
