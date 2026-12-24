package com.rickphobia.ricknotes.panes

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.rickphobia.ricknotes.core.layout.otherPaneDocument
import com.rickphobia.ricknotes.core.layout.paneAt
import com.rickphobia.ricknotes.core.layout.placeOf
import com.rickphobia.ricknotes.viewer.DocumentNavigation
import com.rickphobia.ricknotes.viewer.DocumentScreen
import com.rickphobia.ricknotes.viewer.DocumentTab
import com.rickphobia.ricknotes.viewer.SharedImage
import java.io.File

/**
 * The Tabs of the Pane at [index] below its tab bar. A Tab is opened the first time it is selected
 * and stays open, drawing nothing, while another is selected; a missing one shows [MissingDocument].
 * Each is keyed outside any condition: a key inside one is only matched at the same index, so
 * closing a Tab would reopen every Tab after it.
 */
@Composable
internal fun PaneTabs(
    context: PaneContext,
    index: Int,
    shared: SharedImage?,
    controls: PaneControls,
    modifier: Modifier,
) {
    val layout = context.layout
    val pane = layout.layout.panes.getOrNull(index) ?: return
    val place = layout.layout.placeOf(index)
    val selected = pane.selectedTab.path
    val navigation =
        DocumentNavigation(
            openPdf = { pdf -> layout.change { open(pdf.treePath, startPosition(context.positions, pdf), index) } },
            onBack = context.navigation.back,
            split = { layout.change { focus(index).split() } },
            toggleTree = controls.toggleTree,
            pen = controls.pen,
        )
    // Not Compose state: it only grows while the selected Tab is drawn, so nothing reads it stale.
    controls.switches.opened(place, selected)
    Box(modifier = modifier) {
        pane.tabs.forEachIndexed { tabIndex, tab ->
            key(tab.path) {
                if (tab.missing) {
                    if (tab.path == selected) MissingDocument { layout.change { close(index, tabIndex) } }
                } else if (controls.switches.hasOpened(place, tab.path)) {
                    val document = remember { documentTab(context, place, tab.path, controls.switches) }
                    DocumentScreen(
                        document,
                        context.sources.settings(document.pdf),
                        shared?.takeIf { it.tab.isAt(place, tab.path) },
                        navigation,
                        shown = tab.path == selected,
                    )
                }
            }
        }
    }
}

// Kept while the Tab is open, so it knows its Pane by place: the index changes if the other closes.
private fun documentTab(
    context: PaneContext,
    place: Int,
    path: String,
    switches: OpenTabSwitches,
): DocumentTab {
    val layout = context.layout
    val positions = TabPositions(layout, place, path, context.positions)
    val sends = context.shortcuts.scratchSends
    return DocumentTab(pdfAt(context.studyFolder, path), positions, place, sends, switches.of(place, path)) {
        // Read as Send to opens, so it follows the Layout as it is then.
        layout.layout
            .run { paneAt(place)?.let { otherPaneDocument(it) } }
            ?.let { File(context.studyFolder, it.path) }
    }
}
