package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.inkfile.Chapter
import com.rickphobia.ricknotes.core.inkfile.InkPage

/**
 * What the changes in an [InkHistory] change: a Document's pages in order, its strokes and Pictures
 * in drawing order, and the red strokes no Red mark offers.
 */
internal class InkContent(
    pages: List<InkPage>,
    strokes: List<Stroke>,
    pictures: List<Picture>,
    var chapters: List<Chapter> = emptyList(),
    var hiddenStrokes: Set<StrokeId> = emptySet(),
) {
    val pages = pages.toMutableList()
    val strokes = strokes.toMutableList()
    val pictures = pictures.toMutableList()

    fun remove(ids: InkIds) {
        strokes.removeAll { it.id in ids.strokes }
        pictures.removeAll { it.id in ids.pictures }
    }
}
