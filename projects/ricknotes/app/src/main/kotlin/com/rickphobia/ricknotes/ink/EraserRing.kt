package com.rickphobia.ricknotes.ink

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import androidx.compose.runtime.staticCompositionLocalOf
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.session.ERASER_RADIUS_PT
import kotlin.math.ceil

/** The student's setting: whether pages show an [EraserRing]. */
internal val LocalEraserRing = staticCompositionLocalOf { true }

/** How wide the Eraser reaches on [page], in pixels. Null for what isn't the Eraser: nothing shows under it. */
internal fun PenMode.ringWidthPx(page: PagePlacement): Float? =
    if (this == PenMode.Erase) ERASER_RADIUS_PT * 2 * page.pixelsPerPoint else null

/**
 * Shows over a page how far the hovering Eraser reaches. It is never part of the ink, and takes no touches.
 *
 * A view of its own, no bigger than the ring: following the pen only moves it, so neither the page nor the ring is
 * drawn again. It is hidden by its opacity for the same reason: [setVisibility] would draw the page again.
 *
 * [pageUnder] says which page a stroke begun at a point would be on, if any.
 */
@SuppressLint("ViewConstructor")
internal class EraserRing(
    context: Context,
    private val pageUnder: (ScreenPoint) -> PagePlacement?,
) : View(context) {
    private val ringPx = RING_DP * resources.displayMetrics.density
    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = ringPx
            style = Paint.Style.STROKE
            color = Color.GRAY
        }
    private var mode: PenMode? = null
    private var on = true
    private var widthPx: Float? = null
    private var sizePx = 0

    // Where the pen hovers, while the ring is to show.
    private var pen: ScreenPoint? = null

    // Where it hovered when the ring was hidden, until it moves or leaves.
    private var hiddenAt: ScreenPoint? = null

    val isShowing get() = alpha > 0f

    private val pageResized =
        OnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) hide()
        }

    init {
        alpha = 0f
    }

    // The tablet turned, or a panel opened beside the page: the pen may be over something else now.
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        (parent as View).addOnLayoutChangeListener(pageResized)
    }

    override fun onDetachedFromWindow() {
        (parent as View).removeOnLayoutChangeListener(pageResized)
        super.onDetachedFromWindow()
    }

    /** From now on the ring is [mode]'s. One that is showing goes until the pen moves again. */
    fun show(
        mode: PenMode,
        on: Boolean,
    ) {
        if (mode == this.mode && on == this.on) return
        this.mode = mode
        this.on = on
        hide()
    }

    /** The pen hovers at [at], or over the page no more. */
    fun follow(at: ScreenPoint?) {
        // Compose sends the last hover again after a new layout, also when a dialog or a turned tablet hid the ring.
        if (at != null && at == hiddenAt) return
        hiddenAt = null
        pen = at?.takeIf { on }
        place()
    }

    /** Until the pen moves over the page. */
    fun hide() {
        hiddenAt = pen ?: hiddenAt
        pen = null
        place()
    }

    // A menu or a dialog opened, or the app was left, and no hover event need come to say the pen has gone.
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) hide()
    }

    /** Puts the ring where the pen is. Also for when the page scrolled or zoomed, perhaps under a pen held still. */
    fun place() {
        val at = pen
        val new = at?.let(pageUnder)?.let { mode?.ringWidthPx(it) }
        if (at != null && new != null) {
            become(new)
            translationX = at.x - sizePx / 2f
            translationY = at.y - sizePx / 2f
        }
        alpha = if (new != null) 1f else 0f
    }

    private fun become(new: Float) {
        if (new == widthPx) return
        widthPx = new
        sizePx = ceil(new + ringPx * 2).toInt()
        // Not requestLayout(): that would lay the whole page out again for a ring.
        forceLayout()
        measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        layout(0, 0, sizePx, sizePx)
        invalidate()
    }

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int,
    ) = setMeasuredDimension(sizePx, sizePx)

    override fun onDraw(canvas: Canvas) {
        val widthPx = widthPx ?: return
        val middle = sizePx / 2f
        // Outside the width, so the width is the true one.
        canvas.drawCircle(middle, middle, (widthPx + ringPx) / 2, paint)
    }

    private companion object {
        const val RING_DP = 1f
    }
}
