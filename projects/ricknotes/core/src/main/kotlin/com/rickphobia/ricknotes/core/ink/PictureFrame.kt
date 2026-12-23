package com.rickphobia.ricknotes.core.ink

/** A Picture's place on its page, in PDF points: what [fitPicture] works out for a drop. */
data class PictureFrame(
    val left: Float,
    val top: Float,
    val widthPt: Float,
    val heightPt: Float,
)

/**
 * Where a new Picture goes: at [frame] on page [pageId] or, with [newPage], on a page with that
 * background made right after it.
 */
data class PictureSpot(
    val pageId: PageId,
    val frame: PictureFrame,
    val newPage: PageBackground? = null,
)

// A dropped image takes at most this share of the page's width and of its height, so it lands
// beside the question instead of covering it.
private const val MAX_PAGE_SHARE = 0.5f

/** How big a picture is with room to spare, in points: it is placed no bigger, so it isn't blurry. */
data class PictureSize(
    val widthPt: Float,
    val heightPt: Float,
)

/** [fitPicture] for an image from outside the app, which is never blown up past one pixel per point. */
fun fitPicture(
    widthPx: Int,
    heightPx: Int,
    centre: PagePoint,
    pageWidthPt: Float,
    pageHeightPt: Float,
): PictureFrame = fitPicture(PictureSize(widthPx.toFloat(), heightPx.toFloat()), centre, pageWidthPt, pageHeightPt)

/**
 * Where a picture of [size] put at [centre] goes on a [pageWidthPt] x [pageHeightPt] page: keeping its
 * shape, at most half the page wide and half the page tall, centred there and moved in so it is wholly
 * on the page.
 */
fun fitPicture(
    size: PictureSize,
    centre: PagePoint,
    pageWidthPt: Float,
    pageHeightPt: Float,
): PictureFrame {
    require(size.widthPt > 0 && size.heightPt > 0) { "picture is $size" }
    val scale =
        minOf(pageWidthPt * MAX_PAGE_SHARE / size.widthPt, pageHeightPt * MAX_PAGE_SHARE / size.heightPt, 1f)
    val width = size.widthPt * scale
    val height = size.heightPt * scale
    return PictureFrame(
        left = (centre.x - width / 2).coerceIn(0f, pageWidthPt - width),
        top = (centre.y - height / 2).coerceIn(0f, pageHeightPt - height),
        widthPt = width,
        heightPt = height,
    )
}

// The space left round a picture at the top of a new page.
private const val NEW_PAGE_MARGIN_PT = 28f

// A copied area takes at most this share of a new page's height, so there is room to work below it.
private const val MAX_NEW_PAGE_SHARE = 0.6f

/**
 * Where a copied area [widthPt] x [heightPt] goes on a new [pageWidthPt] x [pageHeightPt] page: at the
 * top, in the middle, at the size it was, or smaller if it needs to be to fit.
 */
fun topOfPage(
    widthPt: Float,
    heightPt: Float,
    pageWidthPt: Float,
    pageHeightPt: Float,
): PictureFrame {
    require(widthPt > 0 && heightPt > 0) { "area is ${widthPt}x$heightPt" }
    val scale =
        minOf(1f, (pageWidthPt - NEW_PAGE_MARGIN_PT * 2) / widthPt, pageHeightPt * MAX_NEW_PAGE_SHARE / heightPt)
    val width = widthPt * scale
    return PictureFrame((pageWidthPt - width) / 2, NEW_PAGE_MARGIN_PT, width, heightPt * scale)
}

// A Picture is never shrunk below this on its short side, in points, so it can still be tapped.
private const val MIN_PICTURE_PT = 20f

/**
 * [frame] resized by dragging its bottom-right corner to [corner] on a [pageWidthPt] x [pageHeightPt]
 * page: its top-left corner stays put, it keeps its shape, it stays on the page and it is never
 * smaller than [MIN_PICTURE_PT] on its short side.
 */
fun resizedPicture(
    frame: PictureFrame,
    corner: PagePoint,
    pageWidthPt: Float,
    pageHeightPt: Float,
): PictureFrame {
    // Follows whichever side the pen pulls further, so the corner never lags behind the pen.
    val wanted = maxOf((corner.x - frame.left) / frame.widthPt, (corner.y - frame.top) / frame.heightPt)
    val smallest = MIN_PICTURE_PT / minOf(frame.widthPt, frame.heightPt)
    val largest = minOf((pageWidthPt - frame.left) / frame.widthPt, (pageHeightPt - frame.top) / frame.heightPt)
    val scale = wanted.coerceAtMost(largest).coerceAtLeast(smallest)
    return frame.copy(widthPt = frame.widthPt * scale, heightPt = frame.heightPt * scale)
}
