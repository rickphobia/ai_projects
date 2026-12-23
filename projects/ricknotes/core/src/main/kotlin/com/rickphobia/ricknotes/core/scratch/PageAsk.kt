package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.boundsOf
import java.io.IOException

/** The student's own question on a page of the Document, which is no Question of the pad. */
data class PageAsk(
    val pageId: PageId,
    /** From 1 through the whole Document. Only for showing: it moves when a page is added. */
    val pageNumber: Int,
    /** Where the new ink is, from the top left corner of the page as it shows. Null when there is none. */
    val boxPt: PageRect?,
    val widthPt: Float,
    val heightPt: Float,
)

/** An Ask about a page whose marker is on disk under [timestamp]. */
class SentAsk(
    val ask: PageAsk,
    val timestamp: Long,
)

/** The page's ink couldn't be saved, so a marker would have pointed at ink that isn't there. */
class PageNotSaved : IOException("the page's ink isn't saved")

/**
 * The box round those of [strokes] drawn after [sinceMs], cut to a page of [widthPt] by [heightPt], or
 * null if there are none. Pasted or moved ink keeps the time it was drawn, so it counts by that.
 */
fun askBox(
    strokes: List<Stroke>,
    sinceMs: Long,
    widthPt: Float,
    heightPt: Float,
): PageRect? =
    boundsOf(strokes.filter { it.drawnAtMs > sinceMs })?.run {
        PageRect(
            left.coerceIn(0f, widthPt),
            top.coerceIn(0f, heightPt),
            right.coerceIn(0f, widthPt),
            bottom.coerceIn(0f, heightPt),
        )
    }
