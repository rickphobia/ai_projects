package com.rickphobia.ricknotes.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.FAINT_ALPHA
import com.rickphobia.ricknotes.ink.LassoSelection
import com.rickphobia.ricknotes.ink.PageInk
import com.rickphobia.ricknotes.ink.copiedInk
import com.rickphobia.ricknotes.ink.rect
import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

// A Picture's image is loaded no bigger than this on its long side: sharp on a full-width page at
// 2x zoom, and a big photo doesn't fill the memory.
internal const val MAX_IMAGE_PX = 2048

// Decoded images kept while the app runs, so scrolling back to a page doesn't flash its Pictures.
private const val CACHE_BYTES = 64 * 1024 * 1024
private const val BYTES_PER_PIXEL = 4

private const val OPAQUE = 255f

private val loadedImages =
    object : LruCache<String, ImageBitmap>(CACHE_BYTES) {
        override fun sizeOf(
            key: String,
            value: ImageBitmap,
        ): Int = value.width * value.height * BYTES_PER_PIXEL
    }

/** What is drawn over a page: its Pictures, then its ink on top, then the outline of a Red mark jumped to. */
@Composable
internal fun PageOverlay(
    ink: DocumentInk,
    redInk: RedInk,
    page: DocumentPage,
    strokeRenderer: CanvasStrokeRenderer,
    circleAsk: CircleAsk? = null,
) {
    val pageWidthPt = page.size.widthPt.toFloat()
    PagePictures(ink, page.id, ink.picturesOn(page.id), pageWidthPt)
    PageInk(ink, page.id, pageWidthPt, strokeRenderer, circleAsk)
    RedMarkBox(redInk, page.id, pageWidthPt)
}

/**
 * Draws [pictures] of [ink] on page [pageId] ([pageWidthPt] points wide), over the page and under
 * its ink, with any carried onto another page hidden here and shown there. Images are in `.assets`;
 * one that can't be read is left out and logged, and stays in the Ink file.
 */
@Composable
private fun PagePictures(
    ink: DocumentInk,
    pageId: PageId,
    pictures: List<Picture>,
    pageWidthPt: Float,
) {
    // Derived, so a drag only recomposes this page when carried Pictures enter or leave it.
    val carried by remember(pageId) {
        derivedStateOf {
            val active = ink.lasso.selection
            if (active != null && active.shownOn == pageId && active.pageId != pageId) {
                ink.lasso.carriedPictures
            } else {
                emptyList()
            }
        }
    }
    (pictures + carried).forEach { picture ->
        key(picture.id.value) { PagePicture(ink, pageId, picture, pageWidthPt) }
    }
}

@Composable
private fun PagePicture(
    ink: DocumentInk,
    pageId: PageId,
    picture: Picture,
    pageWidthPt: Float,
) {
    val assetsFolder = ink.assetsFolder
    val image by produceState(loadedImages.get(picture.imageFile), picture.imageFile) {
        if (value == null) value = withContext(Dispatchers.IO) { load(File(assetsFolder, picture.imageFile)) }
    }
    image?.let { bitmap ->
        Canvas(modifier = Modifier.fillMaxSize().clipToBounds()) {
            val scale = size.width / pageWidthPt
            // Read while drawing, not composing, so a drag redraws the page without recomposing it.
            val at = pictureSpot(ink.lasso.selection, pageId, picture) ?: return@Canvas
            drawImage(
                image = bitmap,
                dstOffset = IntOffset((at.left * scale).roundToInt(), (at.top * scale).roundToInt()),
                dstSize =
                    IntSize(
                        ((at.right - at.left) * scale).roundToInt(),
                        ((at.bottom - at.top) * scale).roundToInt(),
                    ),
                alpha = if (picture.id in copiedInk.leavingPictures) FAINT_ALPHA / OPAQUE else 1f,
            )
        }
    }
}

// Null while this Picture is carried away onto another page.
private fun pictureSpot(
    active: LassoSelection?,
    pageId: PageId,
    picture: Picture,
): PageRect? =
    when {
        active == null -> {
            picture.rect()
        }

        active.picture == picture.id && active.shownOn == pageId -> {
            active.shown
        }

        picture.id in active.movedPictures && active.shownOn == pageId -> {
            active.landing?.applyTo(picture.rect()) ?: picture.rect().movedBy(active.drag)
        }

        picture.id in active.movedPictures && active.pageId == pageId -> {
            null
        }

        else -> {
            picture.rect()
        }
    }

private fun load(file: File): ImageBitmap? =
    decodePicture(file, MAX_IMAGE_PX)?.asImageBitmap()?.also { loadedImages.put(file.name, it) }

/** The Picture image in [file], its long side at most [maxLongSidePx], or null (logged) if it can't be read. */
internal fun decodePicture(
    file: File,
    maxLongSidePx: Int,
): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val longSide = maxOf(bounds.outWidth, bounds.outHeight)
    var sample = 1
    while (longSide / sample > maxLongSidePx) sample *= 2
    val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    if (bitmap == null) AppLog.e("can't draw Picture image ${file.name}; it is kept but not shown")
    return bitmap
}

/** The [pictures] of one page, in drawing order, and the folder their images are in. */
internal class PagePictureFiles(
    val pictures: List<Picture>,
    val assetsFolder: File,
)

/**
 * Draws [files] in page points, their images decoded at most [maxLongSidePx] long and not kept: the
 * page's own cache holds the big ones, for the page on screen.
 */
internal fun android.graphics.Canvas.drawPictures(
    files: PagePictureFiles,
    maxLongSidePx: Int,
) {
    val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
    for (picture in files.pictures) {
        val image = decodePicture(File(files.assetsFolder, picture.imageFile), maxLongSidePx) ?: continue
        val at = picture.rect()
        drawBitmap(image, null, RectF(at.left, at.top, at.right, at.bottom), smooth)
    }
}
