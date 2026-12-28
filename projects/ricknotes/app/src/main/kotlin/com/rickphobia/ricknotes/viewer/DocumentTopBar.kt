package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.session.SaveStatus
import com.rickphobia.ricknotes.home.LocalNewNotebook
import com.rickphobia.ricknotes.home.NotebookButton
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.tell
import com.rickphobia.ricknotes.sendto.ExportButton
import com.rickphobia.ricknotes.sendto.ExportSource
import com.rickphobia.ricknotes.start.StartButton
import com.rickphobia.ricknotes.toolbar.BackButton
import com.rickphobia.ricknotes.toolbar.SidebarButton
import com.rickphobia.ricknotes.toolbar.SplitButton
import com.rickphobia.ricknotes.toolbar.TreeButton
import com.rickphobia.ricknotes.toolbar.UndoRedoButtons
import com.rickphobia.ricknotes.toolbar.ZoomLockButton
import java.io.File

/**
 * Back, the tree drawer, the [sidebar] and split, then [tools] at the end; the tab bar above names the Document.
 * A palm resting on it while the pen writes, in either Pane, presses nothing.
 */
@Composable
internal fun DocumentTopBar(
    navigation: DocumentNavigation,
    sidebar: MutableState<Boolean>?,
    tools: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().palmsOff(navigation.pen).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackButton(navigation.onBack)
        TreeButton(navigation.toggleTree)
        SidebarButton(sidebar)
        SplitButton(navigation.split)
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StartButton()
            NotebookButton(LocalNewNotebook.current)
            tools()
        }
    }
}

/** The Red ink badge, undo and redo of the side [history] is of, and "Not saved" while the ink isn't. */
@Composable
internal fun InkControls(
    ink: DocumentInk,
    redInk: RedInk?,
    history: UndoHistory,
) {
    redInk?.let { RedInkBadge(it) }
    val context = LocalContext.current
    val undo = { if (!history.undo()) context.tell(R.string.undo_not_possible) }
    UndoRedoButtons(history.canUndo, history.canRedo, undo, history.redo)
    if (ink.saveStatus == SaveStatus.FAILED) {
        Text(
            text = stringResource(R.string.not_saved),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

/**
 * [pdf]'s Export button and the zoom lock. After undo and redo, so on a narrow screen these two need a swipe to reach,
 * not the pens or undo.
 */
@Composable
internal fun ToolbarEnd(
    pdf: File,
    export: ExportSource?,
    zoomLocked: MutableState<Boolean>,
) {
    ExportButton(pdf, export)
    ZoomLockButton(zoomLocked)
}
