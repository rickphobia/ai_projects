package com.rickphobia.ricknotes.viewer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.scratch.Asked
import com.rickphobia.ricknotes.core.scratch.Question
import com.rickphobia.ricknotes.core.touch.FingerGestures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val WIDTH_PT = Paper.WIDTH_PT.toFloat()
private const val MARGIN_PT = 24f
private const val TEXT_PT = 14f

/**
 * An asked question as it is drawn over the top of the page that answers it: its picture, or else its
 * words, or else why neither. It is no ink, so no pen, eraser, Lasso or Undo can reach it.
 */
internal class AskedHead private constructor(
    private val picture: Bitmap?,
    private val words: StaticLayout?,
) {
    /** The height it needs across the whole width of the page. */
    val heightPt: Float
        get() =
            when {
                picture != null -> WIDTH_PT * picture.height / picture.width
                words != null -> words.height + 2 * MARGIN_PT
                else -> MARGIN_PT
            }

    /**
     * Draws it in page points, never lower than [boxPt]. The box is as it was when the ink below was
     * begun, so a picture that came after its words is made to fit and can't slide under the ink.
     */
    fun draw(
        canvas: Canvas,
        boxPt: Float,
    ) {
        picture?.let {
            val scale = minOf(WIDTH_PT / it.width, boxPt / it.height)
            val left = (WIDTH_PT - it.width * scale) / 2
            canvas.drawBitmap(it, null, RectF(left, 0f, left + it.width * scale, it.height * scale), smooth)
        }
        words?.let {
            val scale = minOf(1f, boxPt / heightPt)
            canvas.withClip(0f, 0f, WIDTH_PT, boxPt) {
                scale(scale, scale)
                withTranslation(MARGIN_PT, MARGIN_PT) { it.draw(this) }
            }
        }
        canvas.drawLine(0f, boxPt, WIDTH_PT, boxPt, line)
    }

    companion object {
        private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
        private val line = Paint().apply { color = Paper.LINE_COLOUR_ARGB }

        /**
         * What to show for [asked], or [unreadable] when neither its picture nor its words can be read.
         * Slow, so it leaves the caller's thread by itself: on the main one it would hold up the pen.
         */
        suspend fun load(
            asked: Asked?,
            unreadable: String,
        ): AskedHead =
            withContext(Dispatchers.IO) {
                val file = asked?.picture
                val sample = asked?.size?.sampling()
                val picture = if (file != null && sample != null) ReplyPictures.load(file, sample) else null
                if (picture != null) AskedHead(picture, null) else ofWords(asked?.words ?: unreadable)
            }

        private fun ofWords(text: String): AskedHead {
            // Laid out in page points and drawn scaled up, so letters must not snap to whole points.
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG)
            paint.color = Color.BLACK
            paint.textSize = TEXT_PT
            val width = (WIDTH_PT - 2 * MARGIN_PT).toInt()
            return AskedHead(null, StaticLayout.Builder.obtain(text, 0, text.length, paint, width).build())
        }
    }
}

/**
 * The Question a page shows, and the asked [head] at its top if there is one and it has been read. While
 * [zoomLocked] a pinch leaves its zoom alone. [onPaste] hears that ink was pasted on it. The student switched
 * [gestures] on.
 */
internal class ShownQuestion(
    val number: Int,
    val head: AskedHead? = null,
    val zoomLocked: () -> Boolean = { false },
    val onPaste: () -> Unit = {},
    private val gestures: FingerGestures = FingerGestures(),
    val ask: AskCircling<Question>? = null,
) {
    /** The [gestures] a Question has. One finger always scrolls it or turns to another, also with Finger erase on. */
    val tapGestures: FingerGestures get() = gestures.copy(fingerErase = false)
}
