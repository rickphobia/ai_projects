package com.rickphobia.ricknotes.viewer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.ink.authoring.InProgressStrokesView
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.strokesTouched
import com.rickphobia.ricknotes.core.touch.TouchAction
import com.rickphobia.ricknotes.core.touch.TouchEvent
import com.rickphobia.ricknotes.core.touch.TouchInterpreter
import com.rickphobia.ricknotes.core.touch.TouchThresholds
import com.rickphobia.ricknotes.ink.EraserRing
import com.rickphobia.ricknotes.ink.HeldFingerWatch
import com.rickphobia.ricknotes.ink.PenLandings
import com.rickphobia.ricknotes.ink.PenMode
import com.rickphobia.ricknotes.ink.SteadyTouch
import com.rickphobia.ricknotes.ink.askUnbuffered
import com.rickphobia.ricknotes.ink.hitByTap
import com.rickphobia.ricknotes.ink.initSafely
import com.rickphobia.ricknotes.ink.inkBrush
import com.rickphobia.ricknotes.ink.pathOf
import com.rickphobia.ricknotes.ink.timeOf
import com.rickphobia.ricknotes.logging.AppLog

private const val MM_PER_INCH = 25.4f

// Keep the view viewport-sized even for very tall Questions. [QuestionBands] says where the page is in it, for
// drawing and touches alike.
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
internal class QuestionView(
    context: Context,
    private val current: OpenPad,
    var shown: ShownQuestion,
    private val bands: QuestionBands,
    private val lasso: QuestionLasso,
    private val landings: PenLandings,
    circleAsk: CircleAsk?,
) : FrameLayout(context) {
    lateinit var mode: () -> PenMode
    lateinit var switch: (Int) -> Unit
    lateinit var onHeld: (ScreenPoint) -> Unit
    private val number = shown.number
    private val pad = current.pad
    val pixelsPerMm = resources.displayMetrics.xdpi / MM_PER_INCH
    private val touch = TouchInterpreter(shown.tapGestures, TouchThresholds(), pixelsPerMm)
    private val held = HeldFingerWatch(this, touch, TouchThresholds()) { onHeld(it) }
    private val wet = InProgressStrokesView(context)
    val ring = EraserRing(context, bands::pageUnder)
    val circling = QuestionCircling(pad, number, bands, circleAsk)
    private val drawing = QuestionDrawing(pad, number, lasso, resources.displayMetrics.density, circleAsk)
    private val fingers = QuestionFingers(bands, pixelsPerMm, { shown.zoomLocked() }) { switch(it) }

    // Null while the pen that is down came down beside the page: it does nothing.
    private var active: PenMode? = null

    // The one the pen came down on, or for the Eraser the one it is over.
    private var band = bands.working

    // Where the page was when the stroke being written began. The wet line stays with that, so its points do too.
    private var writtenOn: PagePlacement? = null
    val stroke = QuestionStroke(pad, number)
    private val erased = mutableSetOf<StrokeId>()
    private var last: PagePoint? = null
    private var pen: Int? = null

    init {
        addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            bands.resize(right - left, bottom - top)
            lasso.page = bands.pageWith(lasso.selection)
        }
        bands.moved = {
            lasso.page = bands.pageWith(lasso.selection)
            ring.place()
            invalidate()
        }
        addView(wet)
        wet.initSafely()
        landings.onPen = ::onTouchEvent
        landings.onHover = ring::follow
        wet.dropFinished()
        addView(ring)
    }

    fun refresh() {
        lasso.refresh(mode() == PenMode.Lasso)
        lasso.page = bands.pageWith(lasso.selection)
        drawing.refresh()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) = drawing.draw(canvas, bands, shown.head, erased, width.toFloat())

    override fun onInterceptTouchEvent(event: MotionEvent) = true

    override fun dispatchHoverEvent(event: MotionEvent) = onTouchEvent(event)

    override fun onTouchEvent(sent: MotionEvent): Boolean {
        SteadyTouch.read(sent) { event ->
            for (pointer in endingPen(landings.touchesIn(event), event.actionMasked, pen)) {
                if (pointer.penComes) fingers.penCame()
                when (val action = touch.handle(pointer).also(held::after)) {
                    is TouchAction.StartStroke -> {
                        begin(event, pointer)
                        sample(event, pointer.pointerId)
                    }

                    is TouchAction.ExtendStroke -> {
                        askUnbuffered(event)
                        if (active is PenMode.Draw) wet.addToStroke(event, pointer.pointerId)
                        sample(event, pointer.pointerId)
                    }

                    is TouchAction.EndStroke -> {
                        finish(event, pointer.pointerId)
                    }

                    is TouchAction.CancelStroke -> {
                        circling.cancel()
                        lasso.cancel()
                        wet.cancelUnfinishedStrokes()
                        resetPen()
                    }

                    else -> {
                        fingers.handle(action, pointer)
                        current.tapped(number, action, context)
                    }
                }
                touch.tapAt?.let { at ->
                    if (circling.fingerTap() ||
                        tapOutsideLasso(lasso, bands, at, resources.displayMetrics.density)
                    ) {
                        invalidate()
                    }
                }
            }
        }
        return true
    }

    private fun begin(
        event: MotionEvent,
        down: TouchEvent,
    ) {
        pen = down.pointerId
        val at = ScreenPoint(down.x, down.y)
        band = bands.bandAt(at)
        val page = band.pageUnder(at)
        when {
            circling.begin(at, band, lasso::clear) -> {
                if (circling.isActive) askUnbuffered(event)
                active = null
            }

            page == null -> {
                AppLog.d("pen down beside Question $number; no stroke")
                active = null
                lasso.clear()
            }

            else -> {
                askUnbuffered(event)
                active = mode()
                val tool = (active as? PenMode.Draw)?.tool ?: return
                writtenOn = page
                // A finished stroke is cut off at the page's and the band's edges, so the wet one is too.
                wet.maskPath = page.outside(width.toFloat(), height.toFloat(), band, bands.joined)
                val brush = inkBrush(tool.tool, tool.colourArgb, tool.widthPt)
                wet.startStroke(event, down.pointerId, brush, page.viewToPage())
            }
        }
    }

    private fun sample(
        event: MotionEvent,
        pointer: Int,
    ) {
        val drawingOn = writtenOn
        when {
            circling.isActive -> {
                circling.sample(event, pointer, band)
                invalidate()
            }

            drawingOn != null -> {
                // What goes past the line onto another part of the page doesn't show, so it isn't kept.
                stroke.sample(event, pointer, drawingOn) { at -> bands.keptIn(band, at) == at }
            }

            active != null -> {
                sampleActive(event, pointer)
            }
        }
    }

    private fun sampleActive(
        event: MotionEvent,
        pointer: Int,
    ) {
        for (at in event.pathOf(pointer)) {
            if (active == PenMode.Erase) {
                erase(at)
            } else {
                val page = band.page ?: continue
                val point = page.toPage(bands.keptIn(band, at))
                lasso.follow(page, point, resources.displayMetrics.density, isFirst = last == null)
                last = point
            }
        }
        invalidate()
    }

    // Takes what shows under it, so over the other band it goes on with what that one shows.
    private fun erase(at: ScreenPoint) {
        val under = bands.bandAt(at)
        if (under !== band && !bands.joined) last = null
        band = under
        val point = under.page?.toPage(at) ?: return
        erased +=
            strokesTouched(drawing.strokes, QUESTION_PAGE, last ?: point, point)
                .filter { bands.shows(under, it) }
                .map { it.id }
        last = point
    }

    // Commit at pen-up so folding immediately can't lose a stroke waiting for Jetpack Ink's handoff.
    private fun finish(
        event: MotionEvent,
        pointer: Int,
    ) {
        if (circling.isActive) {
            circling.finish(event, pointer, band)
            resetPen()
            return
        }
        sample(event, pointer)
        val tool = (active as? PenMode.Draw)?.tool
        if (tool != null) {
            wet.finishStroke(event, pointer)
            stroke.keep(tool, current.clock.timeOf(event))
        } else if (active == PenMode.Lasso) {
            lasso.finish()
        } else if (erased.isNotEmpty()) {
            pad.erase(number, erased)
        }
        if (active != null) current.revision++
        resetPen()
    }

    private fun resetPen() {
        circling.cancel()
        erased.clear()
        stroke.cancel()
        last = null
        pen = null
        writtenOn = null
        invalidate()
    }
}

private fun tapOutsideLasso(
    lasso: QuestionLasso,
    bands: QuestionBands,
    at: ScreenPoint,
    density: Float,
): Boolean {
    val selected = lasso.selection ?: return false
    val page = bands.bandAt(at).page
    val outside = page == null || !selected.hitByTap(page, page.toPage(at), density)
    if (outside) lasso.clear()
    return outside
}

private fun QuestionLasso.follow(
    page: PagePlacement,
    point: PagePoint,
    density: Float,
    isFirst: Boolean,
) {
    if (isFirst) down(page, point, density)
    sample(point)
}
