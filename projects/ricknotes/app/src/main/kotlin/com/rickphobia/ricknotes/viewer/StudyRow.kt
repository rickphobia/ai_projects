package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.Asked
import com.rickphobia.ricknotes.core.scratch.Rest
import com.rickphobia.ricknotes.rest.rememberBellCheck
import com.rickphobia.ricknotes.toolbar.MenuOverPage
import kotlinx.coroutines.delay

private const val SECOND_MS = 1000L
private const val MINUTE_S = 60

/** The AI panel with Stop and Rest under it. */
@Composable
internal fun AiWithStudyRow(
    ai: BesideAi,
    panel: ScratchPanelState,
    taps: StudyTaps,
    circleEnv: AiCircleEnv? = null,
    asked: List<Asked>? = null,
) = Column {
    Box(Modifier.weight(1f)) { AiPanel(ai.state, panel, circleEnv, asked) }
    StudyRow(taps, ai.palms)
}

/**
 * Stop and Rest, under the AI panel: away from Next, and there while the student does questions. A palm
 * resting there while the [pen] writes beside it presses nothing.
 */
@Composable
internal fun StudyRow(
    taps: StudyTaps,
    pen: PenNearby,
) {
    ShowsBreak()
    val checkBell = rememberBellCheck()
    HorizontalDivider()
    Row(
        // Above the strip where a swipe leaves the app: right after a tap there Android may keep the next one to
        // itself, and an Undo that is lost ends the session.
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .palmsOff(pen)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (taps.stopping.isStopping) {
            // The words are where Stop was, so its double tap doesn't take it back.
            Text(stringResource(R.string.stopping), Modifier.weight(1f).padding(12.dp), maxLines = 1)
            TextButton(taps.stopping::undo) { Text(stringResource(R.string.stop_undo)) }
            return@Row
        }
        TextButton(taps::stop, enabled = taps.isReady) { Text(stringResource(R.string.stop), maxLines = 1) }
        val rest = taps.breaks.rest
        if (rest == null) {
            RestButton { minutes ->
                taps.rest(minutes)
                checkBell()
            }
        } else {
            Text(
                restWords(rest),
                Modifier.weight(1f).padding(horizontal = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
            )
            FilledTonalButton({ taps.breaks.back() }) { Text(stringResource(R.string.rest_back), maxLines = 1) }
        }
    }
}

@Composable
private fun RestButton(begin: (Int) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    Box {
        TextButton({ choosing = true }) { Text(stringResource(R.string.rest), maxLines = 1) }
        MenuOverPage(expanded = choosing, onDismissRequest = { choosing = false }) {
            Rest.CHOICES.forEach { minutes ->
                DropdownMenuItem({ Text(stringResource(R.string.rest_minutes, minutes)) }, {
                    choosing = false
                    begin(minutes)
                })
            }
        }
    }
}

@Composable
private fun restWords(rest: Rest): String {
    val leftMs by produceState(rest.leftMs(System.currentTimeMillis()), rest) {
        while (true) {
            value = rest.leftMs(System.currentTimeMillis())
            // To the next full second, so none is passed over.
            delay(value % SECOND_MS + 1)
            if (value == 0L) break
        }
    }
    if (leftMs == 0L) return stringResource(R.string.rest_over)
    return stringResource(R.string.rest_left, clockWords(leftMs))
}

/** Minutes and seconds, a begun second counted whole: the end shows as the break being over, not as 0:00. */
internal fun clockWords(leftMs: Long): String {
    val seconds = (leftMs + SECOND_MS - 1) / SECOND_MS
    return "${seconds / MINUTE_S}:${(seconds % MINUTE_S).toString().padStart(2, '0')}"
}
