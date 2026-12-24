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
import com.rickphobia.ricknotes.core.touch.PointerKind
import com.rickphobia.ricknotes.core.touch.TouchEvent
import com.rickphobia.ricknotes.core.touch.TouchPhase
import kotlin.math.ceil

/** The student's setting: whether pages show a [HoverDot]. */
internal val LocalHoverDot = staticCompositionLocalOf { true }

/** What a hovering pen shows: a circle of [widthPx] filled with [fillArgb], and a thin ring round it. */
internal data class HoverMark(
    val fillArgb: Int,
    val widthPx: Float,
    val ringArgb: Int,
)

/**
 * What the pen leaves where it lands on [page], never smaller than [smallestPx], and for the Eraser how far it reaches.
 * Null for the Lasso, which leaves nothing.
 */
internal fun PenMode.hoverMark(
    page: PagePlacement,
    smallestPx: Float,
): HoverMark? =
    when (this) {
        is PenMode.Draw -> {
            val widthPx = (tool.widthPt * page.pixelsPerPoint).coerceAtLeast(smallestPx)
            HoverMark(tool.colourArgb, widthPx, if (isLight(tool.colourArgb)) Color.GRAY else Color.WHITE)
        }

        PenMode.Erase -> {
            HoverMark(Color.TRANSPARENT, ERASER_RADIUS_PT * 2 * page.pixelsPerPoint, Color.GRAY)
        }

        PenMode.Lasso -> {
            null
        }
    }

// The ring keeps a yellow dot in sight on white paper and a black one on a dark slide.
private fun isLight(argb: Int): Boolean {
    val brightest = maxOf(argb shr RED_SHIFT and BYTE, argb shr GREEN_SHIFT and BYTE, argb and BYTE)
    return brightest > LIGHT_FROM
}

private const val RED_SHIFT = 16
private const val GREEN_SHIFT = 8
private const val BYTE = 0xFF

// Every pen's strongest colour is below this, and the Highlighter's is not.
private const val LIGHT_FROM = 0xE0

/**
 * Shows over a page where the hovering pen will land. It is never part of the ink, and takes no touches.
 *
 * A view of its own, no bigger than the dot: following the pen only moves it, so neither the page nor the dot is
 * drawn again. It is hidden by its opacity for the same reason: [setVisibility] would draw the page again.
 *
 * [pageUnder] says which page a stroke begun at a point would be on, if any.
 */
@SuppressLint("ViewConstructor")
internal class HoverDot(
    context: Context,
    private val pageUnder: (ScreenPoint) -> PagePlacement?,
) : View(context) {
    private val ringPx = RING_DP * resources.displayMetrics.density
    private val smallestPx = SMALLEST_DP * resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = ringPx }
    private var mode: PenMode? = null
    private var on = true
    private var mark: HoverMark? = null
    private var sizePx = 0

    // Where the pen hovers, while the dot is to show.
    private var pen: ScreenPoint? = null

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

    /** From now on the dot is [mode]'s. One that is showing goes until the pen moves again. */
    fun show(
        mode: PenMode,
        on: Boolean,
    ) {
        if (mode == this.mode && on == this.on) return
        this.mode = mode
        this.on = on
        hide()
    }

    /** Takes each touch and hover on the page. */
    fun follow(touch: TouchEvent) {
        // A resting palm says nothing about where the pen is.
        if (touch.kind != PointerKind.PEN && touch.phase != TouchPhase.CANCEL_ALL) return
        pen = ScreenPoint(touch.x, touch.y).takeIf { on && touch.phase == TouchPhase.HOVER }
        place()
    }

    /** Until the pen next hovers over the page. */
    fun hide() {
        pen = null
        place()
    }

    // A menu or a dialog opened, or the app was left, and no hover event need come to say the pen has gone.
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) hide()
    }

    /** Puts the dot where the pen is. Also for when the page scrolled or zoomed, perhaps under a pen held still. */
    fun place() {
        val at = pen
        val new = at?.let(pageUnder)?.let { mode?.hoverMark(it, smallestPx) }
        if (at != null && new != null) {
            become(new)
            translationX = at.x - sizePx / 2f
            translationY = at.y - sizePx / 2f
        }
        alpha = if (new != null) 1f else 0f
    }

    private fun become(new: HoverMark) {
        if (new == mark) return
        mark = new
        sizePx = ceil(new.widthPx + ringPx * 2).toInt()
        // Not requestLayout(): that would lay the whole page out again for a dot.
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
        val mark = mark ?: return
        val middle = sizePx / 2f
        paint.style = Paint.Style.FILL
        paint.color = mark.fillArgb
        canvas.drawCircle(middle, middle, mark.widthPx / 2, paint)
        // Outside the width, so the width is the true one.
        paint.style = Paint.Style.STROKE
        paint.color = mark.ringArgb
        canvas.drawCircle(middle, middle, (mark.widthPx + ringPx) / 2, paint)
    }

    private companion object {
        const val RING_DP = 1f

        // A pen is 1.5 pt wide: under 2 dp on a page beside another, which is hard to see from writing distance.
        const val SMALLEST_DP = 3f
    }
}
