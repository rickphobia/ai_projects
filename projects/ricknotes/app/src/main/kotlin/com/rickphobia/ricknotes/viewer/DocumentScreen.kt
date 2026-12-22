package com.rickphobia.ricknotes.viewer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.session.SaveStatus
import com.rickphobia.ricknotes.core.session.SessionWarning
import com.rickphobia.ricknotes.files.PdfEntry
import com.rickphobia.ricknotes.home.LocalNewNotebook
import com.rickphobia.ricknotes.home.NotebookButton
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.PenMode
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.sendto.ExportSource
import com.rickphobia.ricknotes.sendto.SendToButton
import com.rickphobia.ricknotes.toolbar.BackButton
import com.rickphobia.ricknotes.toolbar.PenKind
import com.rickphobia.ricknotes.toolbar.PenToolbar
import com.rickphobia.ricknotes.toolbar.SplitButton
import com.rickphobia.ricknotes.toolbar.TreeButton
import com.rickphobia.ricknotes.toolbar.UndoRedoButtons
import com.rickphobia.ricknotes.toolbar.ZoomLockButton
import kotlinx.coroutines.Dispatchers
import java.io.File

private sealed interface Opening {
    data object InProgress : Opening

    data class Ready(
        val pageSizes: List<PageSize>,
        val ink: DocumentInk,
    ) : Opening

    data class Failed(
        val error: DocumentOpenException,
    ) : Opening

    /** What Export with ink reads the ink and Pictures from: null until the ink has loaded. */
    fun exportSource(): ExportSource? =
        (this as? Ready)?.let { ready ->
            ExportSource(ready.ink.assetsFolder, ready.ink::snapshot)
        }
}

/**
 * The Document a Tab of [pane] shows, where the Tab keeps its reading position, [scratchSends] for
 * the number keys, [zoomLocked] while pinches leave its zoom alone, and [otherPane]: the PDF the
 * other Pane shows when Send to can send Both Panes, or null.
 */
internal class DocumentTab(
    val pdf: PdfEntry,
    val positions: ReadingPositions,
    val pane: Int,
    val scratchSends: ScratchSends,
    val zoomLocked: MutableState<Boolean>,
    val otherPane: () -> File?,
) {
    val chapters = ChapterNavigation()
}

/**
 * Where a Document's Tab leads: a PDF dropped onto a page opens with [openPdf], and [split] opens
 * the Document in the other Pane, and [toggleTree] opens or closes the tree drawer.
 */
class DocumentNavigation(
    val openPdf: (PdfEntry) -> Unit,
    val onBack: () -> Unit,
    val split: () -> Unit,
    val toggleTree: () -> Unit,
)

/**
 * One Document's [tab], scrolling continuously from page to page, reopened where the Tab was left.
 * Only a [shown] Tab draws anything; a hidden one keeps its ink open, with its undo history and
 * pen, so switching back finds it as it was.
 * A PDF dropped onto a page is copied into its folder and opened.
 * Tapping the pen in use in the toolbar moves on through the Favourite pens in [settings]; fingers
 * do what it says, and Entries go to the Revision log of its Course folder. A [sharedImage] is
 * placed in the middle of the screen, selected with the Lasso so the pen can move it.
 */
@Composable
internal fun DocumentScreen(
    tab: DocumentTab,
    settings: DocumentSettings,
    sharedImage: SharedImage?,
    navigation: DocumentNavigation,
    shown: Boolean,
) {
    val pdf = tab.pdf
    val scratch = rememberScratchPanel(tab, settings.receiver)
    BackHandler(enabled = shown, onBack = navigation.onBack)
    // Each Document opens with the first Favourite pen.
    val tool = remember(pdf.path) { mutableStateOf<InkTool>(InkTool.Pen(settings.favouritePens.colours.first())) }
    val kind = remember(pdf.path) { mutableStateOf(PenKind.INK) }
    val pages = remember(pdf.path) { PdfPages(File(pdf.path)) }
    val shared =
        remember(pdf.path, sharedImage) { sharedImage?.let { SharedPicture(it) { kind.value = PenKind.LASSO } } }
    DisposableEffect(pages) { onDispose { pages.close() } }
    val opening by rememberOpening(pdf, pages)
    (opening as? Opening.Ready)?.let { InkUpkeep(it, tab, scratch, shown) }
    // Counted in a hidden Tab too, so the badge is right as soon as it shows.
    val redInk = (opening as? Opening.Ready)?.let { rememberRedInk(pdf, pages, it.pageSizes, it.ink, settings.course) }
    scratch.KeepOpen()
    if (!shown) return

    Column(modifier = Modifier.fillMaxSize()) {
        DocumentTopBar(navigation) {
            (opening as? Opening.Ready)?.let { tab.chapters.AddButton(it.ink) }
            SendToButton(File(pdf.path), tab.otherPane, settings.studyFolder, opening.exportSource())
            if (opening is Opening.Ready) scratch.Button()
            PenToolbar(tool, kind, settings.favouritePens)
            (opening as? Opening.Ready)?.let { InkControls(it.ink, redInk) }
            // Last, so on a narrow screen it is this that needs a swipe to reach, not undo.
            ZoomLockButton(tab.zoomLocked)
        }
        when (val current = opening) {
            Opening.InProgress -> {
                Text(stringResource(R.string.opening_document), modifier = Modifier.padding(24.dp))
            }

            is Opening.Failed -> {
                Text(
                    text = current.error.message.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(24.dp),
                )
            }

            is Opening.Ready -> {
                // A Lasso selection only lasts while the Lasso is picked.
                LaunchedEffect(current.ink, kind.value) { if (kind.value != PenKind.LASSO) current.ink.lasso.clear() }
                InkWarnings(current.ink)
                shared?.Bar(current.ink)
                scratch.Beside(
                    OpenDocument(
                        pages,
                        current.pageSizes,
                        pdf.path,
                        tab.positions,
                        tab.chapters,
                        current.ink,
                        settings.fingerGestures,
                        openDropped = { copy -> navigation.openPdf(PdfEntry(copy.path, pdf.folder, copy.name)) },
                        sharedImage = shared?.placement,
                        redInk = checkNotNull(redInk),
                        zoomLocked = tab.zoomLocked,
                    ) { kind.value.mode(tool.value) },
                )
            }
        }
    }
}

private fun PenKind.mode(tool: InkTool): PenMode =
    when (this) {
        PenKind.INK -> PenMode.Draw(tool)
        PenKind.ERASER -> PenMode.Erase
        PenKind.LASSO -> PenMode.Lasso
    }

/**
 * Opens [pages] and the ink of [pdf], off the main thread. A Tab closed while the ink is still
 * opening closes it again, so the Document is not left counted as open (and its Rename and Move
 * refused); once the ink is shown, [InkUpkeep] closes it.
 */
@Composable
private fun rememberOpening(
    pdf: PdfEntry,
    pages: PdfPages,
): State<Opening> =
    produceState<Opening>(Opening.InProgress, pages) {
        try {
            val sizes = pages.open()
            openOrClose(
                Dispatchers.IO,
                open = { DocumentInk.open(File(pdf.path), sizes.size) },
                deliver = { value = Opening.Ready(sizes, it) },
                close = DocumentInk::close,
            )
        } catch (e: DocumentOpenException) {
            AppLog.w("opening a Document failed: ${e.message}", e)
            value = Opening.Failed(e)
        }
    }

/** Back, the tree drawer and split, then [tools] at the end; the tab bar above names the Document. */
@Composable
private fun DocumentTopBar(
    navigation: DocumentNavigation,
    tools: @Composable () -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        BackButton(navigation.onBack)
        TreeButton(navigation.toggleTree)
        SplitButton(navigation.split)
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NotebookButton(LocalNewNotebook.current)
            tools()
        }
    }
}

/** The Red ink badge, undo and redo, and "Not saved" while the ink isn't. */
@Composable
private fun InkControls(
    ink: DocumentInk,
    redInk: RedInk?,
) {
    redInk?.let { RedInkBadge(it) }
    UndoRedoButtons(ink.canUndo, ink.canRedo, ink::undo, ink::redo)
    if (ink.saveStatus == SaveStatus.FAILED) {
        Text(
            text = stringResource(R.string.not_saved),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

/** Keeps an open Document's ink saved, and drawing what its other Tabs change, even while hidden. */
@Composable
private fun InkUpkeep(
    ready: Opening.Ready,
    tab: DocumentTab,
    scratch: ScratchPanel,
    shown: Boolean,
) {
    val ink = ready.ink
    FollowOtherTabs(ink)
    if (!shown) tab.chapters.Hidden(tab, ink, ready.pageSizes)
    LifecycleStartEffect(ink) { onStopOrDispose { ink.saveInBackground() } }
    DisposableEffect(ink) { onDispose { scratch.closeWhenSaved(ink::close) } }
}

/** Draws the strokes another Tab of the same Document adds, erases or undoes, on the next frame. */
@Composable
private fun FollowOtherTabs(ink: DocumentInk) {
    LaunchedEffect(ink) { snapshotFlow { ink.revision }.collect { ink.catchUp() } }
}

@Composable
private fun InkWarnings(ink: DocumentInk) {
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
