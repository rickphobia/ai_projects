package com.rickphobia.ricknotes.viewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

// The reading position is saved this long after it stops changing, and again on leaving.
private const val SAVE_DELAY_MS = 500L

/** Saves where the student is at once in a new Chapter, then each time it stops changing and on leaving. */
@Composable
internal fun SavePosition(
    document: OpenDocument,
    position: () -> ReadingPosition,
) {
    LaunchedEffect(document) {
        document.positions.save(document.path, position())
        snapshotFlow(position).collectLatest {
            delay(SAVE_DELAY_MS)
            document.positions.save(document.path, it)
        }
    }
    DisposableEffect(document) {
        onDispose { document.positions.save(document.path, position()) }
    }
}
