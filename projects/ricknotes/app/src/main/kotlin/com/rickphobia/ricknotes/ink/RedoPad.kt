package com.rickphobia.ricknotes.ink

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.view.MotionEvent
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.withMatrix
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.revisionlog.Redo
import com.rickphobia.ricknotes.core.touch.PointerKind
import com.rickphobia.ricknotes.core.touch.TouchEvent
import com.rickphobia.ricknotes.core.touch.TouchPhase

// A Redo is written in black pen: it is an attempt at the question, not notes on a page.
private val REDO_PEN = InkTool.Pen(PenColour.BLACK)

/**
 * A blank white area where the pen writes a Redo, with the same low-latency Jetpack Ink renderer as
 * a Document. Only the pen writes; fingers and palms do nothing. Strokes are in points of
 * 1 dp from the area's top-left corner and are added to [strokes] the moment the pen lifts.
 */
@Composable
internal fun RedoPad(
    strokes: SnapshotStateList<DrawnStroke>,
    modifier: Modifier = Modifier,
) {
    val renderer = remember { CanvasStrokeRenderer.create() }
    val landings = remember { PenLandings() }
    // Review shows the next card in the same pad, and the view, made once, must then write on that card.
    val current = rememberUpdatedState(strokes)
    Box(modifier = modifier.clipToBounds().background(Color.White)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawStrokes(strokes, renderer, Matrix().apply { setScale(density, density) })
        }
        AndroidView(
            modifier = Modifier.fillMaxSize().then(landings.modifier),
            factory = { context -> RedoPadView(context, landings, ShownStrokes { current.value }) },
        )
    }
}

/**
 * A saved [redo] on white, as written, or shrunk to fit if it was written in a bigger area than
 * this one. A stroke Jetpack Ink can't rebuild is left out (it is logged and stays saved).
 */
@Composable
internal fun SavedRedo(
    redo: Redo,
    modifier: Modifier = Modifier,
) {
    val renderer = remember { CanvasStrokeRenderer.create() }
    val drawn =
        remember(redo) {
            redo.strokes.mapNotNull { stroke ->
                stroke.toMesh()?.let { DrawnStroke(stroke, it) }
            }
        }
    val extentX = remember(redo) { redo.strokes.maxOf { s -> s.points.maxOf { it.x } + s.widthPt } }
    val extentY = remember(redo) { redo.strokes.maxOf { s -> s.points.maxOf { it.y } + s.widthPt } }
    Canvas(modifier = modifier.clipToBounds().background(Color.White)) {
        val scale = minOf(density, size.width / extentX, size.height / extentY)
        drawStrokes(drawn, renderer, Matrix().apply { setScale(scale, scale) })
    }
}

/** Draws [strokes] with [pointsToBox] mapping their points onto the canvas. */
internal fun DrawScope.drawStrokes(
    strokes: List<DrawnStroke>,
    renderer: CanvasStrokeRenderer,
    pointsToBox: Matrix,
) {
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        strokes.filterNot { it.isWet }.forEach {
            // The renderer uses the transform to pick its detail but leaves applying it to us.
            native.withMatrix(pointsToBox) { renderer.draw(native, it.mesh, pointsToBox) }
            it.drawn()
        }
    }
}

// Writing, never clicks, so there is no click to perform.
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class RedoPadView(
    context: Context,
    private val landings: PenLandings,
    strokes: StrokeList,
) : FrameLayout(context) {
    private val inProgress = InProgressStrokesView(context)
    private val penStrokes = PenStrokes(inProgress, strokes, System::currentTimeMillis)

    // Read for each stroke: the student may change the display size while the pad is open.
    private val pixelsToPoints
        get() = Matrix().apply { resources.displayMetrics.density.let { setScale(1 / it, 1 / it) } }

    // The pen's pointer, while it is down.
    private var pen: Int? = null

    init {
        addView(inProgress, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        inProgress.initSafely()
        landings.onPen = ::onTouchEvent
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean = true

    // A palm resting on the pad first is a pointer too, so the pen is followed by its own pointer ID.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        SteadyTouch.read(event, ::follow)
        return true
    }

    private fun follow(event: MotionEvent) = landings.touchesIn(event).forEach { follow(event, it) }

    private fun follow(
        event: MotionEvent,
        touch: TouchEvent,
    ) {
        val id =
            pen ?: run {
                if (touch.kind == PointerKind.PEN && touch.phase == TouchPhase.DOWN) start(event, touch.pointerId)
                return
            }
        when {
            touch.phase == TouchPhase.CANCEL_ALL -> {
                cancel(event)
            }

            touch.pointerId != id -> {}

            touch.phase == TouchPhase.MOVE -> {
                keepUnbuffered(event)
                penStrokes.extend(event, id)
            }

            touch.phase == TouchPhase.UP -> {
                penStrokes.finish(event, id)
                pen = null
            }

            touch.phase == TouchPhase.CANCEL -> {
                cancel(event)
            }
        }
    }

    private fun cancel(event: MotionEvent) {
        pen?.let { penStrokes.cancel(event, it) }
        pen = null
    }

    private fun start(
        event: MotionEvent,
        pointerId: Int,
    ) {
        // Without this Android batches pen samples once per frame, which the pen tip shows as lag.
        requestUnbufferedDispatch(event)
        penStrokes.start(event, pointerId, Redo.PAGE, REDO_PEN, pixelsToPoints)
        pen = pointerId
    }
}

private class ShownStrokes(
    private val current: () -> SnapshotStateList<DrawnStroke>,
) : StrokeList {
    override fun add(stroke: DrawnStroke) {
        current().add(stroke)
    }

    override fun dry(stroke: DrawnStroke): Boolean = current().replaceWet(stroke)
}
