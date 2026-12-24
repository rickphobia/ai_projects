package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.rest.Breaks
import kotlinx.coroutines.delay

// How many rows with "I'm back" are on the screen. Touched only on the main thread.
private var rowsShown by mutableIntStateOf(0)

/** Says that a row that tells of the break shows. */
@Composable
internal fun ShowsBreak() =
    DisposableEffect(Unit) {
        rowsShown++
        onDispose { rowsShown-- }
    }

/** The whole window, where the end of a break shows on every screen. */
@Composable
internal fun BreakSurface(content: @Composable () -> Unit) =
    Surface(modifier = Modifier.fillMaxSize()) { WithBreakOver(Breaks.of(LocalContext.current), content) }

/** [content], with a card over it when a break is over and nothing else on the screen says so. */
@Composable
private fun WithBreakOver(
    breaks: Breaks<*>,
    content: @Composable () -> Unit,
) {
    val pen = remember { PenNearby(PenNearby.PUT_AWAY_MS) }
    Box(Modifier.fillMaxSize().then(pen.modifier)) {
        content()
        val rest = breaks.rest ?: return@Box
        var isOver by remember(rest) { mutableStateOf(rest.isOver(System.currentTimeMillis())) }
        LaunchedEffect(rest) {
            while (!isOver) {
                delay(rest.leftMs(System.currentTimeMillis()) + 1)
                isOver = rest.isOver(System.currentTimeMillis())
            }
        }
        if (!isOver || rowsShown > 0) return@Box
        ElevatedCard(
            Modifier
                .align(Alignment.BottomStart)
                .safeDrawingPadding()
                .padding(8.dp)
                .palmsOff(pen),
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.rest_over), Modifier.padding(end = 16.dp))
                FilledTonalButton({ breaks.back() }) { Text(stringResource(R.string.rest_back)) }
            }
        }
    }
}
