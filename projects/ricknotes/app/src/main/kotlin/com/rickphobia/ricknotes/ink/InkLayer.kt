package com.rickphobia.ricknotes.ink

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.viewinterop.AndroidView
import androidx.ink.authoring.InProgressStrokesView
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.ink.pageAt
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.touch.FingerGestures
import com.rickphobia.ricknotes.core.touch.PointerKind
import com.rickphobia.ricknotes.core.touch.TouchAction
import com.rickphobia.ricknotes.core.touch.TouchInterpreter
import com.rickphobia.ricknotes.core.touch.TouchThresholds
import com.rickphobia.ricknotes.viewer.CircleAsk

/**
 * The layer over an open Document's pages that takes every touch on them: the pen draws in it with
 * Jetpack Ink's low-latency renderer, and fingers move the pages under it through [navigation].
 * It is an Android View, not Compose, because low-latency ink needs the raw [MotionEvent]s.
 */
@Composable
internal fun InkLayer(
    ink: DocumentInk,
    placements: () -> List<PagePlacement>,
    navigation: TouchNavigation,
    penMode: () -> PenMode,
    gestures: FingerGestures,
    circleAsk: CircleAsk? = null,
    onCirclePage: ((PageId, PageRect, Long) -> (() -> Unit)?)? = null,
) {
    val currentPlacements = rememberUpdatedState(placements)
    val currentNavigation = rememberUpdatedState(navigation)
    val mode = rememberUpdatedState(penMode)
    val currentOnCircle = rememberUpdatedState(onCirclePage)
    val landings = remember { PenLandings() }
    val ringOn = LocalEraserRing.current
    val scribbleErases = rememberUpdatedState(LocalScribbleErase.current)
    AndroidView(
        // The ring of an Eraser at the page's edge stays off what is beside it.
        modifier = Modifier.fillMaxSize().clipToBounds().then(landings.modifier),
        factory = { context ->
            val ring = EraserRing(context) { at -> pageAt(currentPlacements.value(), at)?.takeUnless { ink.readOnly } }
            TouchLayerView(context, landings, ring).also { layer ->
                val thresholds = TouchThresholds()
                // The Document screen is made again on the way back from Settings, so the
                // gestures it was made with are always the current ones.
                val interpreter = TouchInterpreter(gestures, thresholds, pixelsPerMm(context))
                val touch =
                    DocumentTouch(
                        inProgress = layer.inProgress,
                        ink = ink,
                        placements = { currentPlacements.value() },
                        navigation = DelegatingNavigation { currentNavigation.value },
                        penMode = { mode.value() },
                        scribbleErases = { scribbleErases.value },
                        circleAsk = circleAsk,
                        onCirclePage = { pageId, boxPt, liftedMs ->
                            currentOnCircle.value?.invoke(pageId, boxPt, liftedMs)
                        },
                    )
                val held =
                    HeldFingerWatch(layer, interpreter, thresholds) { at ->
                        if (currentNavigation.value.held(at)) interpreter.callOffErase()?.let(touch::callOff)
                    }
                layer.onTouch = { view, event ->
                    for (pointer in landings.touchesIn(event)) {
                        if (pointer.kind == PointerKind.PEN) currentNavigation.value.penSeen()
                        val action = interpreter.handle(pointer)
                        touch.carryOut(view, event, action)
                        interpreter.tapAt?.let(touch::tap)
                        held.after(action)
                    }
                }
            }
        },
        update = { layer ->
            layer.ring.show(penMode(), ringOn)
            // Read only so Compose runs this again when the pages scroll or zoom.
            placements().let { layer.ring.place() }
        },
    )
}

private const val MM_PER_INCH = 25.4f

// The screen's real density, not Android's rounded density bucket, so millimetres are millimetres.
internal fun pixelsPerMm(context: Context): Float = context.resources.displayMetrics.xdpi / MM_PER_INCH

// Lets the View, made once, follow a navigation that Compose may replace on recomposition.
private class DelegatingNavigation(
    private val current: () -> TouchNavigation,
) : TouchNavigation {
    override fun stop() = current().stop()

    override fun scroll(action: TouchAction.Scroll) = current().scroll(action)

    override fun pinch(action: TouchAction.Pinch) = current().pinch(action)

    override fun scrollEnd() = current().scrollEnd()

    override fun held(at: ScreenPoint) = current().held(at)

    override fun penSeen() = current().penSeen()
}

// Touches on the pages are writing and moving, never clicks, so there is no click to perform.
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class TouchLayerView(
    context: Context,
    landings: PenLandings,
    val ring: EraserRing,
) : FrameLayout(context) {
    val inProgress = InProgressStrokesView(context)
    var onTouch: (TouchLayerView, MotionEvent) -> Unit = { _, _ -> }

    init {
        addView(inProgress, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        inProgress.initSafely()
        addView(ring)
        landings.onPen = ::onTouchEvent
        landings.onHover = ring::follow
    }

    // Every touch is ours, even if a child of the Ink view would take it.
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean = true

    override fun onTouchEvent(event: MotionEvent): Boolean {
        SteadyTouch.read(event) { onTouch(this, it) }
        return true
    }

    // The pen hovering keeps fingers from counting, so its hover events are ours too.
    override fun dispatchHoverEvent(event: MotionEvent): Boolean {
        onTouch(this, event)
        return true
    }
}
