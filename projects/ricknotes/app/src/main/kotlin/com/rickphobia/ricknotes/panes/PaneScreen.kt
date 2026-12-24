package com.rickphobia.ricknotes.panes

import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.core.layout.MIN_PANE_SHARE
import com.rickphobia.ricknotes.core.layout.makeEqual
import com.rickphobia.ricknotes.core.layout.placeOf
import com.rickphobia.ricknotes.core.layout.setDivider
import com.rickphobia.ricknotes.files.PdfEntry
import com.rickphobia.ricknotes.home.DocumentDrag
import com.rickphobia.ricknotes.home.TreeOpens
import com.rickphobia.ricknotes.settings.LayoutSetting
import com.rickphobia.ricknotes.viewer.DocumentSettings
import com.rickphobia.ricknotes.viewer.PenNearby
import com.rickphobia.ricknotes.viewer.ReadingPositions
import com.rickphobia.ricknotes.viewer.SharedImage
import com.rickphobia.ricknotes.viewer.fingersOnly
import com.rickphobia.ricknotes.viewer.palmsOff

// Thin enough not to cover the page, but visible beside the other Pane.
private val FOCUS_MARK_WIDTH = 2.dp
private const val FOCUS_MARK_ALPHA = 0.6f

// A Pane a Tab is dragged over is marked more boldly than the Focused Pane.
private val DROP_MARK_WIDTH = 4.dp

/** Where the Pane screen leads: Back goes [back]; closing the last Tab goes [home]. */
internal class PaneNavigation(
    val back: () -> Unit,
    val home: () -> Unit,
)

/** What the Pane screen reads from the settings: each Tab's, and the tree drawer's. */
internal class PaneSources(
    val settings: (PdfEntry) -> DocumentSettings,
    val tree: TreeSource,
)

/** What the Pane screen needs from the app: where things are kept, and where it leads. */
internal class PaneContext(
    val studyFolder: String,
    val layout: LayoutSetting<*>,
    val positions: ReadingPositions,
    val shortcuts: KeyShortcuts,
    val sources: PaneSources,
    val navigation: PaneNavigation,
)

/**
 * What every Pane shares: the drags between Panes, the toolbar's tree drawer button, the Tabs' switches, and
 * the [pen] in any Pane, which keeps palms off the tab bars and toolbars of them all.
 */
internal class PaneControls(
    val dragging: TabDragging,
    val toggleTree: () -> Unit,
    val switches: OpenTabSwitches,
    val pen: PenNearby,
)

/**
 * The Document screen: one or two Panes of Tabs, side by side when the screen is wider than tall
 * and stacked otherwise, so turning the tablet never changes the Layout. The divider between them
 * drags to resize them and a double-tap makes them equal, by finger only and not while the pen
 * writes; a Tab long-pressed and dragged onto the other Pane moves there. The toolbar's tree button
 * opens the tree drawer over the Panes. A [sharedImage] goes onto the Tab in view in
 * the Focused Pane. Closing the last Tab goes home.
 */
@Composable
internal fun PaneScreen(
    context: PaneContext,
    sharedImage: SharedImage?,
) {
    val layout = context.layout
    sharedImage?.TellIfNeverPlaced()
    sharedImage?.tab?.follow(layout.layout)
    val paneCount = layout.layout.panes.size
    PaneShortcuts(context)
    MissingDocumentCheck(context.studyFolder, layout)
    if (paneCount == 0) {
        LaunchedEffect(Unit) { context.navigation.home() }
        return
    }
    var treeOpen by remember { mutableStateOf(false) }
    val switches = rememberSaveable(saver = OpenTabSwitches.Saver) { OpenTabSwitches() }
    val moved = remember { MovedTabs() }
    val dragging = remember(context, moved) { TabDragging(context, moved) }
    SideEffect {
        switches.keepOpenTabs(layout.layout)
        moved.keepOpenTabs(layout.layout)
    }
    DisposableEffect(moved) { onDispose { moved.letGoAll() } }
    val pen = remember { PenNearby(PenNearby.PUT_AWAY_MS) }
    val controls = PaneControls(dragging, toggleTree = { treeOpen = !treeOpen }, switches, pen)
    val pane: @Composable (Int, Modifier) -> Unit = { index, modifier ->
        OnePane(context, index, sharedImage, controls, modifier)
    }
    // Follows the finger while the divider is dragged; the Layout is changed (and saved) when it lets go.
    var share by remember(layout.layout.divider) { mutableFloatStateOf(layout.layout.divider) }

    // Each Pane is keyed by its place, outside any condition, so its Tabs stay open when the other closes.
    BoxWithConstraints(modifier = Modifier.fillMaxSize().then(pen.modifier)) {
        val sideBySide = maxWidth > maxHeight
        val length = with(LocalDensity.current) { (if (sideBySide) maxWidth else maxHeight).toPx() }
        val divider =
            DividerActions(
                drag = { share = (share + it / length).coerceIn(MIN_PANE_SHARE, 1 - MIN_PANE_SHARE) },
                dragEnded = { layout.change { setDivider(share) } },
                doubleTap = { layout.change { makeEqual() } },
            )
        val shares = if (paneCount == 1) listOf(1f) else listOf(share, 1 - share)
        PaneRow(sideBySide, Modifier.fillMaxSize()) {
            repeat(paneCount) { index ->
                key(layout.layout.placeOf(index)) {
                    if (index > 0) PaneDivider(sideBySide, divider, Modifier.fingersOnly(pen))
                    pane(index, Modifier.paneShare(shares[index]))
                }
            }
        }
        if (treeOpen) TreeDrawerOver(context, dragging) { treeOpen = false }
    }
}

/**
 * The tree drawer over the Panes: tapping a Document opens it in the Focused Pane and dragging it
 * onto a Pane opens it there, either way closing the drawer with [close].
 */
@Composable
private fun TreeDrawerOver(
    context: PaneContext,
    dragging: TabDragging,
    close: () -> Unit,
) {
    DisposableEffect(dragging) { onDispose { dragging.drawerBounds = null } }
    val opens =
        TreeOpens(
            document = { document ->
                val pdf = pdfAt(context.studyFolder, document.path)
                context.layout.change { open(document.path, startPosition(context.positions, pdf)) }
                close()
            },
            revisionLog = null,
            pdfDrop = null,
            documentDrag =
                DocumentDrag(
                    dragged = dragging::documentDragged,
                    dropped = { document, at -> if (dragging.documentDropped(document, at)) close() },
                ),
        )
    TreeDrawer(
        context.studyFolder,
        context.sources.tree,
        opens,
        close,
        Modifier.onGloballyPositioned { dragging.drawerBounds = it.boundsInRoot() },
    )
}

/**
 * The Pane at [index]: its tab bar, and the selected Tab showing its Document. Touching the Pane
 * anywhere makes it the Focused Pane, which is marked while there are two.
 */
@Composable
private fun OnePane(
    context: PaneContext,
    index: Int,
    shared: SharedImage?,
    controls: PaneControls,
    modifier: Modifier,
) {
    val dragging = controls.dragging
    val layout = context.layout
    val pane = layout.layout.panes.getOrNull(index) ?: return
    val marked = layout.layout.panes.size > 1 && layout.layout.focused == index
    DisposableEffect(index) { onDispose { dragging.paneBounds.remove(index) } }
    val markColour = MaterialTheme.colorScheme.primary
    val mark =
        when {
            dragging.over == index -> Modifier.border(DROP_MARK_WIDTH, markColour)
            marked -> Modifier.border(FOCUS_MARK_WIDTH, markColour.copy(alpha = FOCUS_MARK_ALPHA))
            else -> Modifier
        }

    Column(
        modifier =
            modifier
                .onGloballyPositioned { dragging.paneBounds[index] = it.boundsInRoot() }
                .focusOnTouch(index) { layout.change { focus(index) } }
                .then(mark),
    ) {
        TabBar(
            pane,
            TabActions(
                select = { layout.change { select(index, it) } },
                close = { layout.change { close(index, it) } },
                dragged = { _, at -> dragging.dragged(index, at) },
                dropped = { tab, at -> dragging.dropped(index, tab, at) },
            ),
            Modifier.palmsOff(controls.pen),
        )
        PaneTabs(context, index, shared, controls, Modifier.fillMaxWidth().weight(1f))
    }
}

// Sees every touch before the page, the pen or a button does, and lets it through to them.
private fun Modifier.focusOnTouch(
    index: Int,
    focus: () -> Unit,
) = pointerInput(index) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        focus()
    }
}
