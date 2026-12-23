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
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.revisionlog.EntryKind
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.LassoAction
import com.rickphobia.ricknotes.revisionlog.RevisionLogAdder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Copying and pasting pictures in one page view: what its menus call. [newPage] is a page just added, to scroll to. */
internal class CopyPaste(
    private val scope: CoroutineScope,
    private val copy: LassoCopy,
    private val paste: PicturePaste,
    val newPage: MutableState<PageId?>,
) {
    /** A finger is held at a spot on the pages: Paste may be offered there. */
    val heldAt: (ScreenPoint) -> Unit = paste::heldAt

    val pasteOffered: Boolean get() = paste.offered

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
    val pickLasso by rememberUpdatedState(document.pickLasso)
    val ink = document.ink
    return remember(ink, scope) {
        val newPage = mutableStateOf<PageId?>(null)
        val placer = PicturePlacer(context, ink)
        val clip = AndroidPictureClip(context)
        CopyPaste(
            scope,
            LassoCopy(document.pages, document.pageSizes, ink, placer, clip) { newPage.value = it },
            PicturePaste(ink, placer, clip, { currentPlacements() }) { pickLasso() },
            newPage,
        )
    }
}

/** What the Lasso menu offers for a selection: Delete only when it holds strokes or a Picture. */
@Composable
internal fun lassoActions(
    ink: DocumentInk,
    revisionLog: RevisionLogAdder,
    copyPaste: CopyPaste,
): List<LassoAction> =
    listOfNotNull(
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
