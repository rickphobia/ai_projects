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
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.withClip
import androidx.core.graphics.withMatrix
import androidx.core.graphics.withTranslation
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.session.strokesTouched
import com.rickphobia.ricknotes.core.touch.TouchAction
import com.rickphobia.ricknotes.core.touch.TouchEvent
import com.rickphobia.ricknotes.core.touch.TouchInterpreter
import com.rickphobia.ricknotes.core.touch.TouchThresholds
import com.rickphobia.ricknotes.ink.EraserRing
import com.rickphobia.ricknotes.ink.HeldFingerWatch
import com.rickphobia.ricknotes.ink.LocalEraserRing
import com.rickphobia.ricknotes.ink.LocalScribbleErase
import com.rickphobia.ricknotes.ink.PenLandings
import com.rickphobia.ricknotes.ink.PenMode
import com.rickphobia.ricknotes.ink.SteadyTouch
import com.rickphobia.ricknotes.ink.askUnbuffered
import com.rickphobia.ricknotes.ink.copiedInk
import com.rickphobia.ricknotes.ink.follow
import com.rickphobia.ricknotes.ink.initSafely
import com.rickphobia.ricknotes.ink.inkBrush
import com.rickphobia.ricknotes.ink.pathOf
import com.rickphobia.ricknotes.ink.timeOf
import com.rickphobia.ricknotes.ink.toMesh
import com.rickphobia.ricknotes.ink.withFaint
import com.rickphobia.ricknotes.logging.AppLog
import androidx.ink.strokes.Stroke as InkStroke

private const val MM_PER_INCH = 25.4f

@Composable
internal fun QuestionPage(
    current: OpenPad,
    shown: ShownQuestion,
    scrolls: QuestionScrolls,
    penMode: () -> PenMode,
    switch: (Int) -> Unit,
) {
    val number = shown.number
    val lasso = rememberQuestionLasso(current, number)
    val scroll = remember(current, number) { QuestionScroll(current.pad, number, scrolls) }
    val paste = rememberQuestionPaste(scroll, lasso, shown.onPaste)
    val landings = remember { PenLandings() }
    val ringOn = LocalEraserRing.current
    val scribbleErases = LocalScribbleErase.current
    val besideThePage = MaterialTheme.colorScheme.surfaceVariant.toArgb()
    Box(Modifier.fillMaxSize().clipToBounds().mouseWheel(taken = false) { scroll.by(down = it) }) {
        AndroidView(
            modifier = Modifier.fillMaxSize().then(landings.modifier),
            factory = { scrolls.place.follow(QuestionView(it, current, shown, scroll, lasso, landings), number) },
            update = { view ->
                view.mode = penMode
                view.ring.show(penMode(), ringOn)
                view.stroke.pixelsPerMm = view.pixelsPerMm.takeIf { scribbleErases }
                view.switch = switch
                view.onHeld = paste::heldAt
                view.shown = shown
                view.setBackgroundColor(besideThePage)
                // Read only so Compose runs this again after an edit from Undo, the Lasso or another Pane, or a Cut.
                (current.revision to copiedInk.leaving).let { view.refresh() }
            },
        )
        QuestionLassoMenu(lasso)
        paste.Menu()
    }
}

// Keep the view viewport-sized even for very tall Questions. [QuestionScroll] says where the page is in it, for
// drawing and touches alike.
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class QuestionView(
    context: Context,
    private val current: OpenPad,
    var shown: ShownQuestion,
    private val scroll: QuestionScroll,
    private val lasso: QuestionLasso,
    private val landings: PenLandings,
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
    private val renderer = CanvasStrokeRenderer.create()
    val ring = EraserRing(context, scroll::pageUnder)
    private val pageToView = Matrix()
    private val meshes = mutableMapOf<StrokeId, InkStroke?>()
    private var strokes = emptyList<Stroke>()
    private val fingers = QuestionFingers(scroll, pixelsPerMm, { shown.zoomLocked() }) { switch(it) }

    // Null while the pen that is down came down beside the page: it does nothing.
    private var active: PenMode? = null

    // Where the page was when the stroke being written began. The wet line stays with that, so its points do too.
    private var writtenOn: PagePlacement? = null
    val stroke = QuestionStroke(pad, number)
    private val erased = mutableSetOf<StrokeId>()
    private var last: PagePoint? = null
    private var pen: Int? = null

    init {
        addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            scroll.resize(right - left, bottom - top)
            lasso.page = scroll.page
        }
        scroll.moved = {
            lasso.page = scroll.page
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
        lasso.page = scroll.page
        // Moving (including undo and redo) replaces a stroke but keeps its ID.
        val previous = strokes.associateBy { it.id }
        strokes = pad.question(number).drawingOrder()
        meshes.keys.retainAll(strokes.mapTo(mutableSetOf()) { it.id })
        for (stroke in strokes) {
            if (previous[stroke.id] !== stroke) meshes[stroke.id] = stroke.toMesh()
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val page = scroll.page ?: return
        val right = page.left + page.widthPt * page.pixelsPerPoint
        pageToView.setScale(page.pixelsPerPoint, page.pixelsPerPoint)
        pageToView.postTranslate(page.left, page.top)
        // The paper goes on below the page's bottom, where writing makes it grow.
        canvas.withClip(page.left, 0f, right, height.toFloat()) {
            drawColor(Color.WHITE)
            withMatrix(pageToView) { drawPage(this, zoom = page.pixelsPerPoint * page.widthPt / width) }
        }
    }

    private fun drawPage(
        canvas: Canvas,
        zoom: Float,
    ) {
        pad.question(number).asked?.let { shown.head?.draw(canvas, it.headPt) }
        val selected = lasso.selection
        canvas.withFaint(strokes, copiedInk.leaving, { it.id }) { stroke ->
            val mesh = meshes[stroke.id]?.takeUnless { stroke.id in erased } ?: return@withFaint
            if (selected != null && stroke.id in selected.ids) {
                canvas.withTranslation(selected.drag.dx, selected.drag.dy) {
                    renderer.draw(canvas, mesh, pageToView)
                }
            } else {
                renderer.draw(canvas, mesh, pageToView)
            }
        }
        lasso.draw(canvas, zoom)
    }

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
                        lasso.cancel()
                        wet.cancelUnfinishedStrokes()
                        resetPen()
                    }

                    else -> {
                        fingers.handle(action, pointer)
                        current.tapped(number, action, context)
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
        val page = scroll.pageUnder(ScreenPoint(down.x, down.y))
        if (page == null) {
            AppLog.d("pen down beside Question $number; no stroke")
            active = null
            lasso.clear()
            return
        }
        askUnbuffered(event)
        active = mode()
        val tool = (active as? PenMode.Draw)?.tool ?: return
        writtenOn = page
        // A finished stroke is cut off at the page's edges, so the wet one is too.
        wet.maskPath = page.beside(width.toFloat(), height.toFloat())
        val brush = inkBrush(tool.tool, tool.colourArgb, tool.widthPt)
        wet.startStroke(event, down.pointerId, brush, page.viewToPage())
    }

    private fun sample(
        event: MotionEvent,
        pointer: Int,
    ) {
        val page = (writtenOn ?: scroll.page)?.takeIf { active != null } ?: return
        if (writtenOn != null) return stroke.sample(event, pointer, page)
        for (point in event.pathOf(pointer).map(page::toPage)) {
            if (active == PenMode.Erase) {
                erased += strokesTouched(strokes, QUESTION_PAGE, last ?: point, point).map { it.id }
            } else {
                if (last == null) lasso.down(point)
                lasso.sample(point)
            }
            last = point
        }
        invalidate()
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
        erased.clear()
        stroke.cancel()
        last = null
        pen = null
        writtenOn = null
        invalidate()
    }
}
