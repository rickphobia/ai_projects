package com.rickphobia.ricknotes.viewer

import android.graphics.ImageDecoder
import android.graphics.Rect
import com.rickphobia.ricknotes.snip.toPng
import java.nio.ByteBuffer
import kotlin.math.ceil

/**
 * Only [part] of the page in [png], at its full width so the writing keeps its size in the AI panel. A
 * whole page there would push the answer out of view. Slow.
 */
internal fun cutPicture(
    png: ByteArray,
    part: PagePart,
): ByteArray {
    if (part == PagePart(0f, 1f)) return png
    val picture =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(png))) { decoder, info, _ ->
            val height = info.size.height
            val top = (part.top * height).toInt().coerceAtMost(height - 1)
            val bottom = ceil(part.bottom * height).toInt().coerceIn(top + 1, height)
            decoder.crop = Rect(0, top, info.size.width, bottom)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    try {
        return picture.toPng()
    } finally {
        picture.recycle()
    }
}
