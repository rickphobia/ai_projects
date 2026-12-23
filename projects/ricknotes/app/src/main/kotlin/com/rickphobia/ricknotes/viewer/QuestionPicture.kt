package com.rickphobia.ricknotes.viewer

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withMatrix
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.scratch.Question
import com.rickphobia.ricknotes.ink.toMesh
import com.rickphobia.ricknotes.snip.toPng
import kotlin.math.ceil

// Close to the panel's own size on the tablet, so small writing stays readable.
private const val PIXELS_PER_POINT = 2f

// About 20 A4 pages, 160 MB while it is drawn. A taller Question is left to the sync.
private const val MAX_PIXELS = 40_000_000L

/**
 * The whole page of [question] as a PNG, as the panel draws it, or null when it is too tall. Slow.
 * [head] is the asked question it answers, if any.
 */
internal fun questionPicture(
    question: Question,
    head: AskedHead?,
): ByteArray? {
    val width = ceil(Paper.WIDTH_PT * PIXELS_PER_POINT).toInt()
    val height = ceil(question.heightPt * PIXELS_PER_POINT).toInt()
    if (width.toLong() * height > MAX_PIXELS) return null
    val picture = createBitmap(width, height)
    try {
        val canvas = Canvas(picture)
        canvas.drawColor(Color.WHITE)
        val renderer = CanvasStrokeRenderer.create()
        val pageToPicture = Matrix().apply { setScale(PIXELS_PER_POINT, PIXELS_PER_POINT) }
        canvas.withMatrix(pageToPicture) {
            question.asked?.let { head?.draw(canvas, it.headPt) }
            for (stroke in question.drawingOrder()) {
                stroke.toMesh()?.let { renderer.draw(canvas, it, pageToPicture) }
            }
        }
        return picture.toPng()
    } finally {
        picture.recycle()
    }
}
