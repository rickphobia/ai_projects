package com.rickphobia.ricknotes.ink

import androidx.compose.runtime.staticCompositionLocalOf
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.scribbledOut
import com.rickphobia.ricknotes.logging.AppLog

/** Whether scribbling over ink with a pen erases it (Settings). */
internal val LocalScribbleErase = staticCompositionLocalOf { true }

// On the screen, whatever the zoom: about as tall as a small letter. Filling in an arrowhead takes shorter ones.
private const val SMALLEST_SWING_MM = 3f

/** Which of [strokes] the [written] stroke scribbles out on [page]. */
internal fun scribbledOut(
    written: Stroke,
    strokes: () -> List<Stroke>,
    page: PagePlacement,
    pixelsPerMm: Float,
): Set<StrokeId> =
    written.scribbledOut(strokes, SMALLEST_SWING_MM * pixelsPerMm / page.pixelsPerPoint).also {
        if (it.isNotEmpty()) AppLog.d("scribbled out ${it.size} strokes")
    }

/**
 * Keeps the strokes written on [ink], but one that scribbles others out while it [isOn] erases those instead, as one
 * undo step. The scribble itself is never kept, so the wet layer lets go of it as of a stroke already undone.
 */
internal class ScribblesErase(
    private val ink: DocumentInk,
    private val placements: () -> List<PagePlacement>,
    private val pixelsPerMm: Float,
    private val isOn: () -> Boolean,
) : StrokeList {
    override fun add(stroke: DrawnStroke) {
        val written = stroke.stroke
        val page = placements().firstOrNull { it.pageId == written.pageId }?.takeIf { isOn() }
        val out = page?.let { scribbledOut(written, { ink.on(it.pageId).map(DrawnStroke::stroke) }, it, pixelsPerMm) }
        if (out.isNullOrEmpty()) ink.add(stroke) else ink.delete(out)
    }

    override fun dry(stroke: DrawnStroke): Boolean = ink.dry(stroke)
}
