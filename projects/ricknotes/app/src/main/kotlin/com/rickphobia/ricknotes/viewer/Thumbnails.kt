package com.rickphobia.ricknotes.viewer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.withMatrix
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.DrawnStroke
import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

// About 30 upright pages: the ones in view and a few screens either side.
private const val CACHE_BYTES = 16 * 1024 * 1024

// New ink shows in the thumbnail once the pen has paused this long, not after every stroke.
private const val INK_SETTLE_MS = 500L

/**
 * Small images of a Document's pages, [widthPx] wide, drawn off the main thread. Pages without their
 * ink are kept in a cache of their own, so new ink is drawn over one without drawing the PDF again.
 */
internal class Thumbnails(
    private val pdf: PdfPages,
    private val widthPx: Int,
) {
    private val papers =
        object : LruCache<PageId, Bitmap>(CACHE_BYTES) {
            override fun sizeOf(
                key: PageId,
                value: Bitmap,
            ) = value.allocationByteCount
        }

    /** The thumbnail of [page] of [ink], null until it is drawn. A page not in view is never drawn. */
    @Composable
    fun of(
        page: DocumentPage,
        ink: DocumentInk,
    ): ImageBitmap? {
        val strokes = ink.on(page.id)
        val pictures = ink.picturesOn(page.id)
        var drawn by remember(this, page) { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(this, page, strokes, pictures) {
            if (drawn != null) delay(INK_SETTLE_MS)
            try {
                drawn = draw(page, strokes, pictures, ink.assetsFolder).asImageBitmap()
            } catch (e: PageRenderException) {
                AppLog.e("drawing a thumbnail failed: ${e.message}", e)
            }
        }
        return drawn
    }

    private suspend fun draw(
        page: DocumentPage,
        strokes: List<DrawnStroke>,
        pictures: List<Picture>,
        assetsFolder: File,
    ): Bitmap {
        val paper = papers.get(page.id) ?: paper(page).also { papers.put(page.id, it) }
        if (strokes.isEmpty() && pictures.isEmpty()) return paper
        return withContext(Dispatchers.Default) {
            paper.copy(Bitmap.Config.ARGB_8888, true).also { copy ->
                val scale = widthPx / page.size.widthPt.toFloat()
                val pageToThumbnail = Matrix().apply { setScale(scale, scale) }
                Canvas(copy).withMatrix(pageToThumbnail) {
                    pictures.forEach { drawPicture(it, assetsFolder) }
                    val renderer = CanvasStrokeRenderer.create()
                    // The renderer uses the transform to pick its detail but leaves applying it to us.
                    strokes.forEach { renderer.draw(this, it.mesh, pageToThumbnail) }
                }
            }
        }
    }

    private suspend fun paper(page: DocumentPage): Bitmap {
        val background = page.background ?: return pdf.renderThumbnail(checkNotNull(page.pdfIndex), page.size, widthPx)
        val whole = PixelRect(0, 0, widthPx, page.size.heightPx(widthPx))
        return withContext(Dispatchers.Default) { renderPaperPart(background, page.size, widthPx, whole) }
    }

    // Decoded small and not kept: the page's own cache holds the big image, for the page on screen.
    private fun Canvas.drawPicture(
        picture: Picture,
        assetsFolder: File,
    ) {
        val image = decodePicture(File(assetsFolder, picture.imageFile), widthPx) ?: return
        val right = picture.left + picture.widthPt
        val bottom = picture.top + picture.heightPt
        drawBitmap(image, null, RectF(picture.left, picture.top, right, bottom), Paint(Paint.FILTER_BITMAP_FLAG))
    }
}
