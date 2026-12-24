package com.rickphobia.ricknotes.ink

import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.unit.IntSize
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.touch.PointerKind
import com.rickphobia.ricknotes.core.touch.TouchEvent
import com.rickphobia.ricknotes.core.touch.TouchPhase

/**
 * Makes a pen write on the view it came down on, and on no other, while a palm rests anywhere.
 *
 * Compose sends an Android View a whole gesture or nothing of it, going by where its first touch landed:
 * - It landed on this view: the view gets every event whole, also for a pen that taps the toolbar, the
 *   Lasso menu or the other Pane. [touchesIn] makes that pen's landing a mere move.
 * - It landed on something else: the view gets nothing dependable, so a pen that lands here is handed
 *   to it by [onPen] from the real event, and [touchesIn] keeps the two ways apart.
 * - It landed on this view, but an event before it was taken by something else, such as a hover that reached
 *   two pages at once: Compose then sends the view nothing until every touch has lifted. [handOverUnheard]
 *   sees that the landing never came, and treats it as the case above.
 *
 * Only Compose knows what each touch landed on, so [modifier] goes on the view and notes it.
 */
internal class PenLandings {
    /** The view's `onTouchEvent`: takes the events of a pen Compose doesn't send the view, in its coordinates. */
    var onPen: (MotionEvent) -> Boolean = { false }

    /** Hears where a pen hovers over the view, and null once none does, even while Compose leaves the view out. */
    var onHover: (ScreenPoint?) -> Unit = {}

    val modifier: Modifier = PenLandingsElement(this)

    /** A pen handed over here: its number for Android and for Compose. */
    private class Pen(
        val pointerId: Int,
        val composeId: PointerId,
    )

    private var landedHere = true

    // From a gesture's first touch landing here until every touch that did has lifted, as Compose counts it.
    private var composeSends = false
    private var pen: Pen? = null
    private var handingOver = false

    // Whether Compose has sent the view the landing that began this gesture.
    private var heard = true

    /** What [event] means for the view: only the touches that are its to follow, each of them once. */
    fun touchesIn(event: MotionEvent): List<TouchEvent> {
        if (!handingOver) heard = true
        return event
            .toTouchEvents()
            .filter(::follows)
            .map { if (landsElsewhere(it)) it.copy(phase = TouchPhase.MOVE) else it }
    }

    // The view must hear at once that a pen is near, to hold a resting finger still, but not that it is the pen's page.
    private fun landsElsewhere(touch: TouchEvent) =
        touch.phase == TouchPhase.DOWN && touch.kind == PointerKind.PEN && !landedHere

    private fun follows(touch: TouchEvent): Boolean =
        when {
            touch.phase == TouchPhase.CANCEL_ALL -> true
            handingOver -> touch.pointerId == pen?.pointerId
            else -> touch.pointerId != pen?.pointerId
        }

    /** Before Compose sends the view the same event. */
    fun before(changes: List<PointerInputChange>) {
        val landed = changes.firstOrNull { it.changedToDownIgnoreConsumed() }
        landedHere = landed != null
        val event = SteadyTouch.current ?: return
        if (landed != null) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                composeSends = true
                pen = null
            }
            landed(event, landed.id)
            // One that something round the page took is not the page's to have.
            heard = event.actionMasked != MotionEvent.ACTION_DOWN || landed.isConsumed
        }
        handOver(event, changes)
    }

    private fun landed(
        event: MotionEvent,
        composeId: PointerId,
    ) {
        val isPen = event.getToolType(event.actionIndex) == MotionEvent.TOOL_TYPE_STYLUS
        if (isPen && !composeSends && pen == null) pen = Pen(event.getPointerId(event.actionIndex), composeId)
    }

    private fun handOver(
        event: MotionEvent,
        changes: List<PointerInputChange>,
    ) {
        val here = changes.firstOrNull { it.id == pen?.composeId }?.position
        val index = pen?.let { event.findPointerIndex(it.pointerId) } ?: -1
        if (here == null || index < 0) return
        handingOver = true
        try {
            event.shifted(here.x - event.getX(index), here.y - event.getY(index)) { onPen(it) }
        } finally {
            handingOver = false
        }
    }

    /** After Compose has sent the view a landing, or hasn't though it should have. */
    fun handOverUnheard(changes: List<PointerInputChange>) {
        val event = SteadyTouch.current ?: return
        if (heard) return
        heard = true
        composeSends = false
        landed(event, changes.first { it.changedToDownIgnoreConsumed() }.id)
        handOver(event, changes)
    }

    /** As the view does with a touch Compose sends it, so nothing round the view takes the pen for a tap. */
    fun consumeLanding(changes: List<PointerInputChange>) {
        changes.firstOrNull { it.id == pen?.composeId && it.changedToDownIgnoreConsumed() }?.consume()
    }

    /** Once everything has had the event. */
    fun after(changes: List<PointerInputChange>) {
        if (changes.any { it.id == pen?.composeId && it.changedToUpIgnoreConsumed() }) pen = null
        if (changes.all { it.changedToUpIgnoreConsumed() }) composeSends = false
    }

    /** The gesture was taken away. Compose tells the view only of one it was sending. */
    fun cancelled() {
        onHover(null)
        val told = composeSends
        composeSends = false
        pen = null
        if (told) return
        val now = SystemClock.uptimeMillis()
        val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        onPen(cancel)
        cancel.recycle()
    }
}

private data class PenLandingsElement(
    private val landings: PenLandings,
) : ModifierNodeElement<PenLandingsNode>() {
    override fun create() = PenLandingsNode(landings)

    override fun update(node: PenLandingsNode) {
        node.landings = landings
    }
}

private class PenLandingsNode(
    var landings: PenLandings,
) : Modifier.Node(),
    PointerInputModifierNode {
    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize,
    ) = when (pass) {
        PointerEventPass.Initial -> {
            hovered(pointerEvent)
            landings.before(pointerEvent.changes)
        }

        PointerEventPass.Main -> {
            landings.handOverUnheard(pointerEvent.changes)
            landings.consumeLanding(pointerEvent.changes)
        }

        PointerEventPass.Final -> {
            landings.after(pointerEvent.changes)
        }
    }

    override fun onCancelPointerInput() = landings.cancelled()

    // A finger or a palm says nothing about where the pen is.
    private fun hovered(event: PointerEvent) {
        val pen = event.changes.firstOrNull { it.type == PointerType.Stylus || it.type == PointerType.Eraser } ?: return
        val hovers = event.type != PointerEventType.Exit && !pen.pressed && !pen.previousPressed
        landings.onHover(if (hovers) ScreenPoint(pen.position.x, pen.position.y) else null)
    }
}
