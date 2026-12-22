package com.rickphobia.ricknotes.viewer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.withMatrix
import androidx.core.graphics.withTranslation
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.session.strokesTouched
import com.rickphobia.ricknotes.core.touch.FingerGestures
import com.rickphobia.ricknotes.core.touch.PointerKind
import com.rickphobia.ricknotes.core.touch.TouchAction
import com.rickphobia.ricknotes.core.touch.TouchEvent
import com.rickphobia.ricknotes.core.touch.TouchInterpreter
import com.rickphobia.ricknotes.core.touch.TouchThresholds
import com.rickphobia.ricknotes.ink.PenLandings
import com.rickphobia.ricknotes.ink.PenMode
import com.rickphobia.ricknotes.ink.SteadyTouch
import com.rickphobia.ricknotes.ink.inkBrush
import com.rickphobia.ricknotes.ink.toMesh
import com.rickphobia.ricknotes.ink.toTouchEvents
import kotlin.math.abs
import androidx.ink.strokes.Stroke as InkStroke

private const val MM_PER_INCH = 25.4f
private const val SWIPE_MM = 12f
private val PAGE = PageId.ofPdfPage(0)

@Composable
internal fun QuestionPage(
    current: OpenPad,
    number: Int,
    scrolls: QuestionScrolls,
    penMode: () -> PenMode,
    switch: (Int) -> Unit,
) {
    val lasso = remember(current, number) { QuestionLasso(current, number) }
    val scroll = remember(current, number) { QuestionScroll(current.pad, number, scrolls) }
    val landings = remember { PenLandings() }
    Box(Modifier.fillMaxSize().clipToBounds().mouseWheel(scroll::by)) {
        AndroidView(
            modifier = Modifier.fillMaxSize().then(landings.modifier),
            factory = { QuestionView(it, current, number, scroll, lasso, landings) },
            update = { view ->
                view.mode = penMode
                view.switch = switch
                // Read only so Compose runs this again after an edit from Undo, the Lasso or another Pane.
                current.revision.let { view.refresh() }
            },
        )
        lasso.Menu()
    }
}

// Keep the view viewport-sized even for very tall Questions. All distances except finger
// travel are in PDF points, so rotating or opening a second Pane keeps the same place.
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class QuestionView(
    context: Context,
    private val current: OpenPad,
    private val number: Int,
    private val scroll: QuestionScroll,
    private val lasso: QuestionLasso,
    private val landings: PenLandings,
) : FrameLayout(context) {
    lateinit var mode: () -> PenMode
    lateinit var switch: (Int) -> Unit
    private val pad = current.pad
    private val pixelsPerMm = resources.displayMetrics.xdpi / MM_PER_INCH
    private val touch = TouchInterpreter(FingerGestures(), TouchThresholds(), pixelsPerMm)
    private val wet = InProgressStrokesView(context)
    private val renderer = CanvasStrokeRenderer.create()
    private val pageToView = Matrix()
    private val meshes = mutableMapOf<StrokeId, InkStroke?>()
    private var strokes = emptyList<Stroke>()
    private val scale get() = scroll.scale
    private val offsetPt get() = scroll.offsetPt
    private var origin: TouchEvent? = null
    private var active: PenMode = PenMode.Lasso
    private val stroke = QuestionStroke(pad, number)
    private val erased = mutableSetOf<StrokeId>()
    private var last: PagePoint? = null
    private var pen: Int? = null

    init {
        setBackgroundColor(Color.WHITE)
        addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            scroll.resize(right - left, bottom - top)
        }
        scroll.moved = {
            lasso.scrolledTo(offsetPt)
            invalidate()
        }
        addView(wet)
        wet.eagerInit()
        wet.addFinishedStrokesListener(
            object : InProgressStrokesFinishedListener {
                override fun onStrokesFinished(strokes: Map<InProgressStrokeId, InkStroke>) {
                    wet.removeFinishedStrokes(strokes.keys)
                }
            },
        )
    }

    fun refresh() {
        lasso.refresh(mode() == PenMode.Lasso)
        lasso.scrolledTo(offsetPt)
        // Moving (including undo and redo) replaces a stroke but keeps its ID.
        val previous = strokes.associateBy { it.id }
        strokes = pad.question(number).strokes.sortedBy { it.tool != Tool.HIGHLIGHTER }
        meshes.keys.retainAll(strokes.mapTo(mutableSetOf()) { it.id })
        for (stroke in strokes) {
            if (previous[stroke.id] !== stroke) meshes[stroke.id] = stroke.toMesh()
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        pageToView.setScale(scale, scale)
        pageToView.preTranslate(0f, -offsetPt)
        canvas.withMatrix(pageToView) {
            val selected = lasso.selection
            for (stroke in strokes) {
                val mesh = meshes[stroke.id]?.takeUnless { stroke.id in erased } ?: continue
                if (selected != null && stroke.id in selected.ids) {
                    canvas.withTranslation(selected.drag.dx, selected.drag.dy) {
                        renderer.draw(canvas, mesh, pageToView)
                    }
                } else {
                    renderer.draw(canvas, mesh, pageToView)
                }
            }
            lasso.draw(canvas)
        }
    }

    override fun onInterceptTouchEvent(event: MotionEvent) = true

    override fun dispatchHoverEvent(event: MotionEvent) = onTouchEvent(event)

    override fun onTouchEvent(sent: MotionEvent): Boolean {
        SteadyTouch.read(sent) { event ->
            if (landings.elsewhere(event)) return@read
            for (pointer in endingPen(event.toTouchEvents(), event.actionMasked, pen)) {
                // A resting finger may shift while writing and lift after the pen lockout expires.
                if (pointer.kind == PointerKind.PEN) origin = null
                when (val action = touch.handle(pointer)) {
                    is TouchAction.StartStroke -> {
                        begin(event, pointer.pointerId)
                        sample(event, pointer.pointerId)
                    }

                    is TouchAction.ExtendStroke -> {
                        if (active is PenMode.Draw) wet.addToStroke(event, pointer.pointerId)
                        sample(event, pointer.pointerId)
                    }

                    is TouchAction.EndStroke -> {
                        finish(event, pointer.pointerId)
                    }

                    is TouchAction.CancelStroke -> {
                        lasso.cancel()
                        wet.cancelUnfinishedStrokes()
                        resetPen()
                    }

                    else -> {
                        navigate(action, pointer)
                    }
                }
            }
        }
        return true
    }

    private fun begin(
        event: MotionEvent,
        pointer: Int,
    ) {
        requestUnbufferedDispatch(event)
        pen = pointer
        active = mode()
        val tool = (active as? PenMode.Draw)?.tool ?: return
        val transform =
            Matrix().apply {
                setScale(1 / scale, 1 / scale)
                postTranslate(0f, offsetPt)
            }
        wet.startStroke(event, pointer, inkBrush(tool.tool, tool.colourArgb, tool.widthPt), transform)
    }

    private fun navigate(
        action: TouchAction,
        pointer: TouchEvent,
    ) {
        if (action == TouchAction.ScrollStart) origin = pointer
        val start = origin ?: return
        // A second finger or a rejected palm cannot finish or cancel the first finger's swipe.
        if (pointer.pointerId != start.pointerId) return
        // Count travel right through lift, including a fast swipe's last unbatched sample.
        val dx = pointer.x - start.x
        val dy = pointer.y - start.y
        when (action) {
            is TouchAction.Scroll -> {
                if (abs(dy) > abs(dx)) scroll.by(-action.dy)
            }

            TouchAction.ScrollEnd -> {
                origin = null
                if (abs(dx) > maxOf(abs(dy), pixelsPerMm * SWIPE_MM)) switch(if (dx < 0) 1 else -1)
            }

            is TouchAction.Pinch, is TouchAction.Reject -> {
                origin = null
            }

            else -> {}
        }
    }

    private fun sample(
        event: MotionEvent,
        pointer: Int,
    ) {
        val index = event.findPointerIndex(pointer)
        val point = PagePoint(event.getX(index) / scale, offsetPt + event.getY(index) / scale)
        if (active == PenMode.Lasso) {
            if (last == null) lasso.down(point)
            last = point
            lasso.sample(point)
            invalidate()
        } else if (active == PenMode.Erase) {
            erased += strokesTouched(strokes, PAGE, last ?: point, point).map { it.id }
            last = point
            invalidate()
        } else if (active is PenMode.Draw) {
            for (i in 0 until event.historySize) {
                stroke.sample(
                    StrokePoint(
                        event.getHistoricalX(index, i) / scale,
                        offsetPt + event.getHistoricalY(index, i) / scale,
                        event.getHistoricalPressure(index, i).coerceIn(0f, 1f),
                        event.getHistoricalEventTime(i) - event.downTime,
                    ),
                )
            }
            val pressure = event.getPressure(index).coerceIn(0f, 1f)
            stroke.sample(StrokePoint(point.x, point.y, pressure, event.eventTime - event.downTime))
        }
    }

    // Commit at pen-up so folding immediately can't lose a stroke waiting for Jetpack Ink's handoff.
    private fun finish(
        event: MotionEvent,
        pointer: Int,
    ) {
        sample(event, pointer)
        val tool = (active as? PenMode.Draw)?.tool
        if (tool != null) {
            wet.finishStroke(event, pointer)
            stroke.keep(tool, current.clock.nowMs())
        } else if (active == PenMode.Lasso) {
            lasso.finish()
        } else if (erased.isNotEmpty()) {
            pad.erase(number, erased)
        }
        current.revision++
        resetPen()
    }

    private fun resetPen() {
        erased.clear()
        stroke.cancel()
        last = null
        pen = null
        invalidate()
    }
}
