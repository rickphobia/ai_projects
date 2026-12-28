package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.session.PageRect
import java.io.IOException

/** Smallest width or height, in PDF points, for a circle not to count as a slip of the pen. */
const val MIN_CIRCLE_PT = 4f

/** The student's own question on a page of the Document, which is no Question of the pad. */
data class PageAsk(
    val pageId: PageId,
    /** From 1 through the whole Document. Only for showing: it moves when a page is added. */
    val pageNumber: Int,
    /** Where the circle is, from the top left corner of the page as it shows. Null when there is none. */
    val boxPt: PageRect?,
    val widthPt: Float,
    val heightPt: Float,
    val circled: Boolean = false,
)

/** An Ask about a page whose marker is on disk under [timestamp]. */
class SentAsk(
    val ask: PageAsk,
    val timestamp: Long,
)

/** The page's ink couldn't be saved, so a marker would have pointed at ink that isn't there. */
class PageNotSaved : IOException("the page's ink isn't saved")

/**
 * The box round [loop] cut to a page of [widthPt] by [heightPt], or null if empty or narrower/shorter
 * than [MIN_CIRCLE_PT] (a slip of the pen).
 */
fun circleBox(
    loop: List<PagePoint>,
    widthPt: Float,
    heightPt: Float,
): PageRect? {
    if (loop.isEmpty()) return null
    val left = loop.minOf { it.x }.coerceIn(0f, widthPt)
    val top = loop.minOf { it.y }.coerceIn(0f, heightPt)
    val right = loop.maxOf { it.x }.coerceIn(0f, widthPt)
    val bottom = loop.maxOf { it.y }.coerceIn(0f, heightPt)
    return PageRect(left, top, right, bottom).takeIf { right - left >= MIN_CIRCLE_PT && bottom - top >= MIN_CIRCLE_PT }
}
