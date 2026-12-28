package com.rickphobia.ricknotes.viewer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import com.rickphobia.ricknotes.snip.toPng
import java.nio.ByteBuffer

/**
 * Only [part] of the page in [png], placed at its horizontal position on a white strip as wide as
 * the page so a small circle isn't blown up to the AI panel's width. Slow.
 */
internal fun cutPicture(
    png: ByteArray,
    part: PagePart,
): ByteArray {
    if (part == PagePart.WHOLE) return png
    var pageWidth = 0
    var crop = PixelCrop(0, 0, 1, 1)
    val cropped =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(png))) { decoder, info, _ ->
            pageWidth = info.size.width
            crop = cropBounds(info.size.width, info.size.height, part)
            decoder.crop = Rect(crop.left, crop.top, crop.right, crop.bottom)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    return try {
        if (crop.left == 0 && crop.right == pageWidth) cropped.toPng() else onWhiteStrip(cropped, pageWidth, crop)
    } finally {
        cropped.recycle()
    }
}

private fun onWhiteStrip(
    cropped: Bitmap,
    pageWidth: Int,
    crop: PixelCrop,
): ByteArray {
    val strip = createBitmap(pageWidth, crop.bottom - crop.top)
    return try {
        Canvas(strip).apply {
            drawColor(Color.WHITE)
            drawBitmap(cropped, crop.left.toFloat(), 0f, null)
        }
        strip.toPng()
    } finally {
        strip.recycle()
    }
}
