package com.rickphobia.ricknotes.viewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.revisionlog.EntryKind
import com.rickphobia.ricknotes.core.scratch.WritingSide
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.InkCopier
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.ink.LassoAction
import com.rickphobia.ricknotes.ink.LassoSelection
import com.rickphobia.ricknotes.ink.rect
import com.rickphobia.ricknotes.ink.tell
import com.rickphobia.ricknotes.revisionlog.RevisionLogAdder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File

/**
 * Copying and pasting ink and pictures in one page view: what its menus call. [newPage] is a page just added,
 * to scroll to.
 */
internal class CopyPaste(
    private val scope: CoroutineScope,
    private val ink: DocumentInk,
    private val copier: InkCopier,
    private val copy: LassoCopy,
    private val paste: PagePaste,
    val newPage: MutableState<PageId?>,
) {
    /** A finger is held at a spot on the pages: Paste may be offered there. */
    val heldAt: (ScreenPoint) -> Unit = paste::heldAt

    val pasteOffered: Boolean get() = paste.offered

    fun copyInk() {
        val selection = ink.lasso.selection ?: return
        copier.copy(selection.ids, holdsPicture(selection))
    }

    /** The selection is let go of, so that the cut ink shows faint and Undo gives it up. */
    fun cutInk() {
        val selection = ink.lasso.selection ?: return
        ink.lasso.clear()
        copier.cut(selection.ids, holdsPicture(selection))
    }

    private fun holdsPicture(selection: LassoSelection) =
        ink.picturesOn(selection.pageId).map { it.rect() }.any {
            PagePoint(it.left, it.top) in selection.snipArea && PagePoint(it.right, it.bottom) in selection.snipArea
        }

    fun copyAsPicture() {
        scope.launch { copy.toClipboard() }
    }

    fun copyToNewPage() {
        scope.launch { copy.toNewPage() }
    }

    /** Pastes in the middle of what shows of [page] in a view of [screen]. */
    fun pasteOnto(
        page: PageId,
        screen: ViewportSize,
    ) {
        scope.launch { paste.onto(page, screen) }
    }

    @Composable
    fun HeldMenu() = paste.HeldMenu(scope)
}

/** The [CopyPaste] of [document]'s page view, whose pages are at [placements]. */
@Composable
internal fun rememberCopyPaste(
    document: OpenDocument,
    placements: () -> List<PagePlacement>,
): CopyPaste {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentPlacements by rememberUpdatedState(placements)
    val onPaste by rememberUpdatedState(document.onPaste)
    val ink = document.ink
    return remember(ink, scope) {
        val newPage = mutableStateOf<PageId?>(null)
        val placer = PicturePlacer(context, ink)
        val clip = AndroidPictureClip(context)
        val pdf = File(document.path)
        val copier = InkCopier(ink.side, { InkSessions.side(pdf) }, tell = context::tell)
        CopyPaste(
            scope,
            ink,
            copier,
            LassoCopy(document.pages, document.pageSizes, ink, placer, clip) { newPage.value = it },
            PagePaste(ink, copier, placer, clip, { currentPlacements() }) { onPaste(WritingSide.PAGE) },
            newPage,
        )
    }
}

/** What the Lasso menu offers for a selection: Copy and Cut for strokes, Delete for a Picture too. */
@Composable
internal fun lassoActions(
    ink: DocumentInk,
    revisionLog: RevisionLogAdder,
    copyPaste: CopyPaste,
): List<LassoAction> {
    val holdsInk =
        ink.lasso.selection
            ?.ids
            ?.isNotEmpty() == true
    return listOfNotNull(
        LassoAction(R.drawable.ic_copy, stringResource(R.string.copy_ink), copyPaste::copyInk).takeIf { holdsInk },
        LassoAction(R.drawable.ic_cut, stringResource(R.string.cut_ink), copyPaste::cutInk)
            .takeIf { holdsInk && !ink.readOnly },
        LassoAction(R.drawable.ic_delete, stringResource(R.string.delete_selection), ink.lasso::delete)
            .takeIf { ink.lasso.selection?.holdsSomething == true },
        LassoAction(R.drawable.ic_copy_picture, stringResource(R.string.copy_as_picture), copyPaste::copyAsPicture),
        LassoAction(R.drawable.ic_copy_to_new_page, stringResource(R.string.copy_to_new_page)) {
            copyPaste.copyToNewPage()
        },
        LassoAction(R.drawable.ic_add_mistake, stringResource(R.string.add_mistake)) {
            revisionLog.add(EntryKind.MISTAKE)
        },
        LassoAction(R.drawable.ic_add_key_point, stringResource(R.string.add_key_point)) {
            revisionLog.add(EntryKind.KEY_POINT)
        },
    )
}
