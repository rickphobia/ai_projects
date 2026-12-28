package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.session.SessionWarning
import com.rickphobia.ricknotes.ink.DocumentInk

/** Keeps an open Document's ink saved, and drawing what its other Tabs change, even while hidden. */
@Composable
internal fun InkUpkeep(
    ink: DocumentInk,
    pageSizes: List<PageSize>,
    tab: DocumentTab,
    scratch: ScratchPanel,
    shown: Boolean,
) {
    FollowOtherTabs(ink)
    if (!shown || !scratch.showsPage) tab.chapters.Hidden(tab, ink, pageSizes)
    LifecycleStartEffect(ink) { onStopOrDispose { ink.saveInBackground() } }
    DisposableEffect(ink) { onDispose { scratch.closeWhenSaved(ink::close) } }
}

/** Draws the strokes another Tab of the same Document adds, erases or undoes, on the next frame. */
@Composable
private fun FollowOtherTabs(ink: DocumentInk) {
    LaunchedEffect(ink) { snapshotFlow { ink.revision }.collect { ink.catchUp() } }
}

@Composable
internal fun InkWarnings(ink: DocumentInk) {
    ink.warnings.forEach { InkWarning(it) }
    ConflictWarning(ink)
}

@Composable
private fun InkWarning(warning: SessionWarning) {
    val text =
        when (warning) {
            is SessionWarning.InkFileUnreadable -> {
                stringResource(R.string.ink_file_unreadable, warning.error.fileName, warning.error.reason)
            }

            is SessionWarning.ChaptersIgnored -> {
                stringResource(R.string.chapters_ignored)
            }

            is SessionWarning.PdfPageCountChanged -> {
                stringResource(R.string.pdf_page_count_changed, warning.recordedPages, warning.nowPages)
            }
        }
    Text(
        text = text,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    )
}
