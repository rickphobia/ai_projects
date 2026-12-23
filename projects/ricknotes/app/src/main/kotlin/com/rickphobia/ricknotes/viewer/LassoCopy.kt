package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.snip.AreaPicture
import com.rickphobia.ricknotes.snip.SnipRegion
import com.rickphobia.ricknotes.snip.renderArea
import java.io.IOException

/**
 * Copies the area the Lasso went round, as it looks on the page with its Pictures and ink: onto
 * [clip], or onto a new page after it, which [onNewPage] gets. Nothing changes, and a message says
 * so, if it can't. Call on the main thread.
 */
internal class LassoCopy(
    private val pages: PdfPages,
    private val pageSizes: List<PageSize>,
    private val ink: DocumentInk,
    private val placer: PicturePlacer,
    private val clip: PictureClip,
    private val onNewPage: (PageId) -> Unit,
) {
    // A second tap while the first is still drawing would add a second page.
    private var busy = false

    suspend fun toClipboard() = withArea { area, _ -> clip.put(area.png) }

    suspend fun toNewPage() =
        withArea { area, from ->
            placer.placeOnNewPage(area, from) { picture ->
                ink.lasso.clear(selecting = picture)
                onNewPage(picture.pageId)
            }
        }

    private suspend fun withArea(use: suspend (AreaPicture, PageId) -> Unit) {
        val selection = ink.lasso.selection
        val page = documentPages(ink.pages, pageSizes).firstOrNull { it.id == selection?.pageId }
        val snip = page?.let { SnipRegion.of(checkNotNull(selection).snipArea, it.size) }
        if (busy || page == null || snip == null) {
            AppLog.w("Lasso area not copied: busy $busy, page ${page != null}, on the page ${snip != null}")
            return
        }
        busy = true
        try {
            use(draw(page, snip), page.id)
        } catch (e: PageRenderException) {
            AppLog.e("Lasso area not copied: its page couldn't be drawn", e)
            placer.tell(R.string.copy_picture_failed)
        } catch (e: IOException) {
            AppLog.e("Lasso area not copied: it couldn't be written", e)
            placer.tell(R.string.copy_picture_failed)
        } finally {
            busy = false
        }
    }

    private suspend fun draw(
        page: DocumentPage,
        snip: SnipRegion,
    ): AreaPicture {
        // Read here, on the main thread: the meshes are drawn again on the render thread.
        val strokes = ink.on(page.id).map { it.mesh }
        return renderArea(pages, page, snip, PagePictureFiles(ink.picturesOn(page.id), ink.assetsFolder), strokes)
    }
}
