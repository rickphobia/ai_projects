package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.toolbar.MenuOverPage
import kotlinx.coroutines.delay

private const val LOOK_AGAIN_MS = 100L

// Room for the longest line about a tap in three rows of small print, as high as the buttons. Half a
// tablet held upright has 231 dp under the page, and 133 dp under a Question.
private val LINE_MIN_WIDTH = 224.dp

/**
 * The buttons under a writing side: [left], then Next at the right end, where it stays in a narrow
 * panel. Between them is the line that says what the last tap waits for, or above them where that is
 * too narrow. The room for it is there with nothing to say too, so neither the page nor a button ever moves.
 * A palm resting there while the [pen] writes above presses nothing.
 * It is above the strip where a swipe leaves the app: right after a tap there Android may keep the next one.
 */
@Composable
internal fun WritingRow(
    waiting: WaitingState,
    pen: PenNearby,
    next: @Composable () -> Unit,
    circleAsk: CircleAsk? = null,
    left: @Composable () -> Unit,
) = Layout(
    contents =
        listOf(
            { Row(Modifier.horizontalScroll(rememberScrollState())) { left() } },
            { Box { next() } },
            {
                when {
                    circleAsk?.isPending == true -> CircleAskUndoSlot(circleAsk)
                    circleAsk?.isActive == true -> CircleAskHintSlot()
                    else -> WaitingRow(waiting)
                }
            },
        ),
    modifier =
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .palmsOff(pen)
            .padding(horizontal = 8.dp),
) { (buttons, end, line), constraints ->
    val width = constraints.maxWidth
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val nextButton = end.single().measure(loose)
    val sends = buttons.single().measure(loose.copy(maxWidth = (width - nextButton.width).coerceAtLeast(0)))
    val height = maxOf(nextButton.height, sends.height)
    val between = width - nextButton.width - sends.width
    val fits = between >= LINE_MIN_WIDTH.roundToPx()
    val room =
        if (fits) Constraints.fixed(between, height) else Constraints.fixed(width, SLOT_HEIGHT.roundToPx())
    val says = line.single().measure(room)
    val above = if (fits) 0 else says.height
    layout(width, above + height) {
        sends.placeRelative(0, above + (height - sends.height) / 2)
        nextButton.placeRelative(width - nextButton.width, above + (height - nextButton.height) / 2)
        says.placeRelative(if (fits) sends.width else 0, 0)
    }
}

/**
 * Goes on at once, or asks first about a break and about unsent writing on the page [shown]. [passed] runs when it went
 * on without sending that page.
 */
@Composable
internal fun NextButton(
    state: NextState,
    shown: Int?,
    passed: () -> Unit = {},
) {
    var asking by remember(state, shown) { mutableStateOf(false) }
    var endingBreak by remember(state, shown) { mutableStateOf(false) }
    val goOn = {
        if (state.asksFirst()) {
            asking = true
        } else if (state.goOn()) {
            passed()
        }
    }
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
            onClick = { if (state.isResting) endingBreak = true else goOn() },
            enabled = state.isReady && !off,
        ) { Text(stringResource(R.string.next)) }
        MenuOverPage(expanded = endingBreak, onDismissRequest = { endingBreak = false }) {
            Text(stringResource(R.string.rest_end), Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            DropdownMenuItem({ Text(stringResource(R.string.rest_end_yes)) }, {
                endingBreak = false
                state.endBreak()
                goOn()
            })
            DropdownMenuItem({ Text(stringResource(R.string.rest_end_no)) }, { endingBreak = false })
        }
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

@Composable
private fun CircleAskHintSlot() =
    Row(Modifier.fillMaxSize().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.ask_circle_hint),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }

@Composable
private fun CircleAskUndoSlot(circleAsk: CircleAsk) =
    Row(Modifier.fillMaxSize().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.ask_circle_pending),
            Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        TextButton(
            onClick = circleAsk::undo,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        ) {
            Text(stringResource(R.string.ask_undo))
        }
    }
