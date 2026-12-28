package com.rickphobia.ricknotes.viewer

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import com.rickphobia.ricknotes.snip.toPng
import java.nio.ByteBuffer
import kotlin.math.ceil

/** Pixel bounds of a cut region inside a page image. */
internal data class PixelCrop(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)

/** Pixel rectangle to cut for [part] on a [width] by [height] page image. */
internal fun cropBounds(
    width: Int,
    height: Int,
    part: PagePart,
): PixelCrop {
    val left = (part.left * width).toInt().coerceIn(0, width - 1)
    val top = (part.top * height).toInt().coerceIn(0, height - 1)
    val right = ceil(part.right * width).toInt().coerceIn(left + 1, width)
    val bottom = ceil(part.bottom * height).toInt().coerceIn(top + 1, height)
    return PixelCrop(left, top, right, bottom)
}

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
        if (crop.left == 0 && crop.right == pageWidth) {
            cropped.toPng()
        } else {
            val strip = createBitmap(pageWidth, crop.bottom - crop.top)
            try {
                Canvas(strip).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(cropped, crop.left.toFloat(), 0f, null)
                }
                strip.toPng()
            } finally {
                strip.recycle()
            }
        }
    } finally {
        cropped.recycle()
    }
}
