package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.touch.TouchThresholds
import kotlin.math.hypot

private val LOOP_LINE = 2.dp
private const val DASH_PX = 12f

/**
 * Intercepts pen (stylus) strokes and clean finger taps in [PointerEventPass.Initial] while Ask
 * circling is on. Finger drags pass through to scroll the list or move a live drawing.
 */
internal fun Modifier.aiPanelCircling(
    env: AiCircleEnv,
    circling: AiPanelCircling,
): Modifier =
    pointerInput(env, circling) {
        val thresholds = TouchThresholds()
        val slopPx = viewConfiguration.touchSlop
        awaitPointerEventScope {
            trackPanelPointers(env, circling, slopPx, thresholds.tapMaxMs)
        }
    }

private suspend fun AwaitPointerEventScope.trackPanelPointers(
    env: AiCircleEnv,
    circling: AiPanelCircling,
    slopPx: Float,
    tapMaxMs: Long,
) {
    var penId: PointerId? = null
    val penPoints = mutableListOf<PagePoint>()
    var finger: FingerTap? = null
    try {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val changes = event.changes
            val activePen = penId?.let { id -> changes.firstOrNull { it.id == id } }
            if (penId != null && activePen == null) {
                penId = null
                penPoints.clear()
                circling.cancelPen()
            }
            if (activePen != null) {
                if (handleActivePen(activePen, penPoints, circling)) penId = null
                continue
            }
            if (!env.isActive) {
                finger = null
                continue
            }
            val downPen = changes.firstOrNull { it.isPen() && it.changedToDownIgnoreConsumed() }
            if (downPen != null) {
                downPen.consume()
                val start = PagePoint(downPen.position.x, downPen.position.y)
                if (circling.startPen(start)) {
                    penId = downPen.id
                    penPoints.clear()
                    penPoints.add(start)
                }
                finger = null
                continue
            }
            finger = handleFinger(changes, finger, env, slopPx, tapMaxMs)
        }
    } finally {
        if (penId != null) circling.cancelPen()
    }
}

private fun handleActivePen(
    change: PointerInputChange,
    points: MutableList<PagePoint>,
    circling: AiPanelCircling,
): Boolean {
    // Only consume active touches, never hover events.
    if (change.pressed || change.previousPressed) change.consume()
    val passed = change.historical.map { PagePoint(it.position.x, it.position.y) }
    val point = PagePoint(change.position.x, change.position.y)
    points.addAll(passed)
    points.add(point)
    circling.movePen(point, passed)
    if (!change.changedToUpIgnoreConsumed()) return false
    circling.finishPen(points.toList())
    points.clear()
    return true
}

private class FingerTap(
    val id: PointerId,
    val startX: Float,
    val startY: Float,
    val downMs: Long,
    var clean: Boolean = true,
)

private fun handleFinger(
    changes: List<PointerInputChange>,
    current: FingerTap?,
    env: AiCircleEnv,
    slopPx: Float,
    tapMaxMs: Long,
): FingerTap? =
    when {
        changes.count { it.pressed } > 1 -> {
            current?.apply { clean = false }
        }

        current == null -> {
            changes
                .firstOrNull { !it.isPen() && it.changedToDownIgnoreConsumed() && !it.isConsumed }
                ?.let { FingerTap(it.id, it.position.x, it.position.y, it.uptimeMillis) }
        }

        else -> {
            updateFinger(changes, current, env, slopPx, tapMaxMs)
        }
    }

private fun updateFinger(
    changes: List<PointerInputChange>,
    current: FingerTap,
    env: AiCircleEnv,
    slopPx: Float,
    tapMaxMs: Long,
): FingerTap? {
    val change = changes.firstOrNull { it.id == current.id } ?: return null
    val moved = hypot(change.position.x - current.startX, change.position.y - current.startY)
    if (moved > slopPx || change.uptimeMillis - current.downMs > tapMaxMs) current.clean = false
    return if (!change.changedToUpIgnoreConsumed()) {
        current
    } else {
        if (current.clean && !change.isConsumed) {
            change.consume()
            env.circleAsk.turnOff()
        }
        null
    }
}

/** Draws the Ask circling loop over the AI panel, moving with its item if the list scrolls. */
@Composable
internal fun AiLoopOverlay(
    env: AiCircleEnv,
    circling: AiPanelCircling,
    list: LazyListState,
) {
    if (circling.loopHidden) return
    val loop = env.circleAsk.loop
    val target = loop?.target as? AskTarget.Item ?: return
    val accent = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxSize().clipToBounds()) {
        val shiftY =
            if (target.itemKey.isEmpty()) {
                0f
            } else {
                list.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.key == target.itemKey }
                    ?.offset
                    ?.toFloat() ?: return@Canvas
            }
        val points = loop.points
        if (points.isEmpty()) return@Canvas
        val path = Path()
        points.forEachIndexed { index, point ->
            if (index == 0) {
                path.moveTo(point.x, point.y + shiftY)
            } else {
                path.lineTo(point.x, point.y + shiftY)
            }
        }
        val line =
            Stroke(width = LOOP_LINE.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(DASH_PX, DASH_PX)))
        drawPath(path, accent, style = line)
    }
}
