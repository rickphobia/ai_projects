package com.rickphobia.ricknotes.viewer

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
