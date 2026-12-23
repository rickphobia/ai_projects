package com.rickphobia.ricknotes.viewer

import android.graphics.Canvas
import android.graphics.Matrix
import androidx.core.graphics.withMatrix
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.ink.DocumentInk
import androidx.ink.strokes.Stroke as InkStroke

/** What lies over one page, each in drawing order: its [pictures], then its [strokes] on top. */
internal class OverPage(
    val pictures: PagePictureFiles,
    val strokes: List<InkStroke>,
)

/** What lies over [pageId] now. Read it on the main thread: the meshes are drawn again on the render thread. */
internal fun DocumentInk.overPage(pageId: PageId) =
    OverPage(PagePictureFiles(picturesOn(pageId), assetsFolder), on(pageId).map { it.mesh })

/** Draws [strokes] with [pageToCanvas], which maps page points to this canvas. */
internal fun Canvas.drawStrokes(
    strokes: List<InkStroke>,
    pageToCanvas: Matrix,
) {
    val renderer = CanvasStrokeRenderer.create()
    // The renderer uses the transform to pick its detail but leaves applying it to us.
    withMatrix(pageToCanvas) { strokes.forEach { renderer.draw(this, it, pageToCanvas) } }
}
