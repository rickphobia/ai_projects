package com.rickphobia.ricknotes.viewer

import androidx.compose.runtime.Composable
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.ink.pageAt
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.PasteSpot
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.InkCopier
import com.rickphobia.ricknotes.ink.copiedInk
import com.rickphobia.ricknotes.ink.rect
import com.rickphobia.ricknotes.ink.selection
import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Pastes what was copied last onto a page of [ink], ink from the Lasso or the picture in [clip], selected
 * so the pen can move and resize it straight away ([onPaste] picks the tool for that), unless it is ink with
 * Pictures. [placements] gives where each page is now. The clipboard itself is only read once Paste is tapped.
 */
internal class PagePaste(
    private val ink: DocumentInk,
    private val copier: InkCopier,
    private val placer: PicturePlacer,
    private val clip: PictureClip,
    private val placements: () -> List<PagePlacement>,
    private val onPaste: () -> Unit,
) {
    private val held = HeldPaste()

    val offered: Boolean get() = !ink.readOnly && (copiedInk.isThere || clip.holdsPicture)

    private val pastesInk: Boolean get() = copiedInk.isNewerThan(if (clip.holdsPicture) clip.copiedMs else 0)

    /** A finger was held at [point]: offers Paste there, on a page, but no picture on a Picture. True if it did. */
    fun heldAt(point: ScreenPoint): Boolean {
        val page = pageAt(placements(), point) ?: return false
        val onPage = page.toPage(point)
        val isFree = pastesInk || ink.picturesOn(page.pageId).none { onPage in it.rect() }
        val offers = isFree && offered
        if (offers) held.offerAt(point)
        return offers
    }

    /** Pastes round [point] on the page there. */
    suspend fun at(point: ScreenPoint) {
        pageAt(placements(), point)?.let { paste(it, point) }
    }

    /** Pastes onto [pageId], in the middle of what shows of it in a view of [screen]. */
    suspend fun onto(
        pageId: PageId,
        screen: ViewportSize,
    ) {
        placements().firstOrNull { it.pageId == pageId }?.let { paste(it, middleShown(it, screen)) }
    }

    private suspend fun paste(
        page: PagePlacement,
        point: ScreenPoint,
    ) {
        if (pastesInk) return pasteInk(page, point)
        val picture = clip.read()
        if (picture == null) {
            AppLog.w("nothing pasted: the clipboard holds no picture")
            placer.tell(R.string.paste_no_picture)
            return
        }
        placer.place(picture, page, point) { placed ->
            copiedInk.drop()
            onPaste()
            ink.lasso.clear(selecting = placed.selection())
        }
    }

    private suspend fun pasteInk(
        page: PagePlacement,
        point: ScreenPoint,
    ) {
        val spot = PasteSpot(page.pageId, page.toPage(point), page.widthPt, page.heightPt)
        val pasted = copier.pasteWithPictures(spot) ?: return
        ink.catchUp()
        onPaste()
        // Ink pasted with a Picture is left unselected; a loop round both moves them together.
        ink.lasso.clear(selecting = pasted.strokes.selection().takeIf { pasted.pictures.isEmpty() })
    }

    /** Put it over the pages, filling the screen. */
    @Composable
    fun HeldMenu(scope: CoroutineScope) = held.Menu { point -> scope.launch { at(point) } }
}

/** The middle of the part of [page] that shows in a view of [screen]. */
internal fun middleShown(
    page: PagePlacement,
    screen: ViewportSize,
): ScreenPoint {
    val whole =
        PageRect(
            page.left,
            page.top,
            page.left + page.widthPt * page.pixelsPerPoint,
            page.top + page.heightPt * page.pixelsPerPoint,
        )
    return ScreenPoint(
        (maxOf(whole.left, 0f) + minOf(whole.right, screen.width.toFloat())) / 2,
        (maxOf(whole.top, 0f) + minOf(whole.bottom, screen.height.toFloat())) / 2,
    )
}
