package com.rickphobia.ricknotes.snip

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import androidx.core.graphics.withMatrix
import com.rickphobia.ricknotes.core.revisionlog.Snips
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.viewer.DocumentPage
import com.rickphobia.ricknotes.viewer.OverPage
import com.rickphobia.ricknotes.viewer.PagePictureFiles
import com.rickphobia.ricknotes.viewer.PdfPages
import com.rickphobia.ricknotes.viewer.drawPictures
import com.rickphobia.ricknotes.viewer.drawStrokes
import com.rickphobia.ricknotes.viewer.renderPaperPart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

// PNG ignores the quality setting: it is always lossless.
private const val PNG_QUALITY = 100

// Not red, so it stands out from the red ink it surrounds, as the outline on the page does.
private const val OUTLINE_ARGB = 0xFF1565C0.toInt()

// The outline's line, in PDF points, so it looks the same whatever the Snip's size.
private const val OUTLINE_WIDTH_PT = 2f

/**
 * Draws the two Snips of [snip] on [page] off the main thread: the page with its Pictures (front),
 * and the same with the ink of [over] on top and [outline] (in page points) around it when given
 * (back). A PDF page is drawn from [pages]; an Inserted page's paper is drawn by the app. The PDF,
 * the Pictures and the strokes are only read.
 */
internal suspend fun renderSnips(
    pages: PdfPages,
    page: DocumentPage,
    snip: SnipRegion,
    over: OverPage,
    outline: PageRect? = null,
): Snips {
    val front = renderPage(pages, page, snip, over.pictures)
    return withContext(Dispatchers.Default) {
        val back = front.copy(Bitmap.Config.ARGB_8888, true)
        try {
            val pixelsPerPoint = snip.pixelsPerPoint(page.size)
            Canvas(back).drawStrokes(over.strokes, pageToSnip(snip, pixelsPerPoint))
            outline?.let { drawOutline(back, snip, pixelsPerPoint, it) }
            Snips(front.toPng(), back.toPng())
        } finally {
            front.recycle()
            back.recycle()
        }
    }
}

/** Part of a page as a [png], [widthPx] by [heightPx] pixels, that is [widthPt] by [heightPt] on its page. */
internal class AreaPicture(
    val png: ByteArray,
    val widthPx: Int,
    val heightPx: Int,
    val widthPt: Float,
    val heightPt: Float,
)

/**
 * Draws [snip] of [page] as it looks on screen, off the main thread: the page, then its Pictures and
 * ink from [over].
 */
internal suspend fun renderArea(
    pages: PdfPages,
    page: DocumentPage,
    snip: SnipRegion,
    over: OverPage,
): AreaPicture {
    val area = renderPage(pages, page, snip, over.pictures)
    return withContext(Dispatchers.Default) {
        try {
            val scale = snip.pixelsPerPoint(page.size)
            Canvas(area).drawStrokes(over.strokes, pageToSnip(snip, scale))
            AreaPicture(area.toPng(), area.width, area.height, area.width / scale, area.height / scale)
        } finally {
            area.recycle()
        }
    }
}

/** The page with its [pictures] and no ink, on white paper, in a bitmap that can be drawn on. */
private suspend fun renderPage(
    pages: PdfPages,
    page: DocumentPage,
    snip: SnipRegion,
    pictures: PagePictureFiles,
): Bitmap {
    val background = page.background
    val drawn =
        if (background != null) {
            withContext(Dispatchers.Default) { renderPaperPart(background, page.size, snip.pageWidthPx, snip.region) }
        } else {
            pages.renderPart(checkNotNull(page.pdfIndex), page.size, snip.pageWidthPx, snip.region)
        }
    val pageToSnip = pageToSnip(snip, snip.pixelsPerPoint(page.size))
    withContext(Dispatchers.Default) {
        Canvas(drawn).withMatrix(pageToSnip) { drawPictures(pictures, SNIP_MAX_LONG_EDGE_PX) }
    }
    return drawn
}

private fun pageToSnip(
    snip: SnipRegion,
    pixelsPerPoint: Float,
) = Matrix().apply {
    setScale(pixelsPerPoint, pixelsPerPoint)
    postTranslate(-snip.region.left.toFloat(), -snip.region.top.toFloat())
}

private fun drawOutline(
    target: Bitmap,
    snip: SnipRegion,
    pixelsPerPoint: Float,
    outline: PageRect,
) {
    val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = OUTLINE_ARGB
            strokeWidth = OUTLINE_WIDTH_PT * pixelsPerPoint
        }
    Canvas(target).drawRect(
        outline.left * pixelsPerPoint - snip.region.left,
        outline.top * pixelsPerPoint - snip.region.top,
        outline.right * pixelsPerPoint - snip.region.left,
        outline.bottom * pixelsPerPoint - snip.region.top,
        paint,
    )
}

internal fun Bitmap.toPng(): ByteArray =
    ByteArrayOutputStream().use { out ->
        check(compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, out)) { "a ${width}x$height PNG failed to encode" }
        out.toByteArray()
    }
