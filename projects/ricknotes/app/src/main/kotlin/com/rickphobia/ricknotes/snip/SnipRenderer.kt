package com.rickphobia.ricknotes.snip

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import androidx.core.graphics.withMatrix
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import com.rickphobia.ricknotes.core.revisionlog.Snips
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.viewer.DocumentPage
import com.rickphobia.ricknotes.viewer.PagePictureFiles
import com.rickphobia.ricknotes.viewer.PdfPages
import com.rickphobia.ricknotes.viewer.drawPictures
import com.rickphobia.ricknotes.viewer.renderPaperPart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import androidx.ink.strokes.Stroke as InkStroke

// PNG ignores the quality setting: it is always lossless.
private const val PNG_QUALITY = 100

// Not red, so it stands out from the red ink it surrounds, as the outline on the page does.
private const val OUTLINE_ARGB = 0xFF1565C0.toInt()

// The outline's line, in PDF points, so it looks the same whatever the Snip's size.
private const val OUTLINE_WIDTH_PT = 2f

/**
 * Draws the two Snips of [snip] on [page] off the main thread: the page alone (front) and the page
 * with [strokes] over it, in drawing order, and [outline] (in page points) around them when given
 * (back). A PDF page is drawn from [pages]; an Inserted page's paper is drawn by the app. The PDF
 * and the strokes are only read.
 */
internal suspend fun renderSnips(
    pages: PdfPages,
    page: DocumentPage,
    snip: SnipRegion,
    strokes: List<InkStroke>,
    outline: PageRect? = null,
): Snips {
    val front = renderPage(pages, page, snip)
    return withContext(Dispatchers.Default) {
        val back = front.copy(Bitmap.Config.ARGB_8888, true)
        try {
            val pixelsPerPoint = snip.pixelsPerPoint(page.size)
            drawStrokes(back, snip, pixelsPerPoint, strokes)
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
 * Draws [snip] of [page] as it looks on screen, off the main thread: the page, then [pictures], then
 * [strokes] in drawing order.
 */
internal suspend fun renderArea(
    pages: PdfPages,
    page: DocumentPage,
    snip: SnipRegion,
    pictures: PagePictureFiles,
    strokes: List<InkStroke>,
): AreaPicture {
    val area = renderPage(pages, page, snip)
    return withContext(Dispatchers.Default) {
        try {
            val scale = snip.pixelsPerPoint(page.size)
            Canvas(area).withMatrix(pageToSnip(snip, scale)) { drawPictures(pictures, SNIP_MAX_LONG_EDGE_PX) }
            drawStrokes(area, snip, scale, strokes)
            AreaPicture(area.toPng(), area.width, area.height, area.width / scale, area.height / scale)
        } finally {
            area.recycle()
        }
    }
}

/** The page alone, on white paper, in a bitmap that can be drawn on. */
private suspend fun renderPage(
    pages: PdfPages,
    page: DocumentPage,
    snip: SnipRegion,
): Bitmap {
    val background =
        page.background
            ?: return pages.renderPart(checkNotNull(page.pdfIndex), page.size, snip.pageWidthPx, snip.region)
    return withContext(Dispatchers.Default) { renderPaperPart(background, page.size, snip.pageWidthPx, snip.region) }
}

private fun pageToSnip(
    snip: SnipRegion,
    pixelsPerPoint: Float,
) = Matrix().apply {
    setScale(pixelsPerPoint, pixelsPerPoint)
    postTranslate(-snip.region.left.toFloat(), -snip.region.top.toFloat())
}

private fun drawStrokes(
    target: Bitmap,
    snip: SnipRegion,
    pixelsPerPoint: Float,
    strokes: List<InkStroke>,
) {
    val canvas = Canvas(target)
    val renderer = CanvasStrokeRenderer.create()
    val pageToSnip = pageToSnip(snip, pixelsPerPoint)
    // The renderer uses the transform to pick its detail but leaves applying it to us.
    canvas.withMatrix(pageToSnip) { strokes.forEach { renderer.draw(canvas, it, pageToSnip) } }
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
