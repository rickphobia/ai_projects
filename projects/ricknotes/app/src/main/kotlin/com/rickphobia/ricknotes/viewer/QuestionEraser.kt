package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.strokesTouched

/** Tracks strokes erased across Question bands during one pen gesture. */
internal class QuestionEraser(
    private val bands: QuestionBands,
) {
    val ids = mutableSetOf<StrokeId>()
    private var last: PagePoint? = null

    /** Erases what shows under [at] and returns the band it is now over. */
    fun erase(
        at: ScreenPoint,
        current: QuestionScroll,
        strokes: List<Stroke>,
    ): QuestionScroll {
        val under = bands.bandAt(at)
        if (under !== current && !bands.joined) last = null
        val point = under.page?.toPage(at) ?: return under
        ids +=
            strokesTouched(strokes, QUESTION_PAGE, last ?: point, point)
                .filter { bands.shows(under, it) }
                .map { it.id }
        last = point
        return under
    }

    fun clear() {
        ids.clear()
        last = null
    }
}
