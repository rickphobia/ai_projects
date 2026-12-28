package com.rickphobia.ricknotes.viewer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.scratch.ItemAbout
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.logging.AppLog

/** Where an Ask loop is being drawn or waits for Undo. */
internal sealed interface AskTarget {
    data class Page(
        val pageId: PageId,
    ) : AskTarget

    data class Question(
        val questionId: Int,
    ) : AskTarget

    /** An item in the AI panel, or empty [itemKey] while the loop is still being drawn. */
    data class Item(
        val itemKey: String,
        val about: ItemAbout,
    ) : AskTarget
}

/**
 * The shared Ask-by-circling [state] and the [freeze] action for one writing side.
 * [enabled] says whether this Pane can send an Ask right now (for instance, its scratch pad is held).
 */
internal class AskCircling<in S>(
    val state: CircleAsk,
    val enabled: () -> Boolean = { true },
    val freeze: (S, PageRect, Long) -> (() -> Unit)? = { _, _, _ -> null },
) {
    /** True while circling is on and this Pane can send what is circled. */
    val isActive: Boolean get() = state.isActive && enabled()
}

/** A loop being drawn on [target], or held while Undo shows. */
internal class CircleAskLoop(
    val target: AskTarget,
) {
    val points = mutableStateListOf<PagePoint>()
}

// By Document, while the app runs, so both Panes and both sides share one state. Touched only on the main thread.
private val circleAsksByDocument = mutableMapOf<String, CircleAsk>()

internal fun circleAskOf(path: String): CircleAsk = circleAsksByDocument.getOrPut(path) { CircleAsk() }

/** Sends any pending circled Ask on the Document at [path] at once. */
internal fun settleCircleAsk(path: String) {
    circleAsksByDocument[path]?.settle()
}

/** Sends every pending circled Ask across open Documents at once. */
internal fun settleAllCircleAsks() {
    circleAsksByDocument.values.toList().forEach(CircleAsk::settle)
}

/**
 * Ask-by-circling state for one Document: off, on (waiting for a circle), drawing a loop, or holding
 * a frozen Ask for [UNDO_MS] before it goes out. Turning it on or lifting a valid circle updates both
 * Panes and both writing sides together.
 */
internal class CircleAsk(
    private val log: (String) -> Unit = AppLog::i,
    private val later: Later = onMainThread,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private class Pending(
        val loop: CircleAskLoop,
        val send: () -> Unit,
        val timer: Scheduled,
    )

    private var active by mutableStateOf(false)
    private var drawing by mutableStateOf<CircleAskLoop?>(null)
    private var pending by mutableStateOf<Pending?>(null)

    /** True while the Ask switch is on and waiting for a circle. */
    val isActive: Boolean get() = active

    /** True while the loop is frozen and Undo is offered. */
    val isPending: Boolean get() = pending != null

    /** The loop to draw right now: either being drawn or waiting for Undo. */
    val loop: CircleAskLoop? get() = drawing ?: pending?.loop

    /** Ask was tapped: send any pending Ask first, then switch circling on or off. */
    fun toggle() {
        settle()
        active = !active
        drawing = null
        log(if (active) "Ask circling turned on" else "Ask circling turned off")
    }

    /** A clean finger tap turns circling off without touching a pending Undo. */
    fun turnOff() {
        if (!active) return
        active = false
        drawing = null
        log("Ask circling turned off")
    }

    /** The pen went down on [target] at [point]. Returns false when circling isn't on. */
    fun down(
        target: AskTarget,
        point: PagePoint,
    ): Boolean {
        if (!active || drawing != null) return false
        drawing = CircleAskLoop(target).apply { points.add(point) }
        return true
    }

    /** The pen moved on [target] through [passed] to [point]. */
    fun moveTo(
        target: AskTarget,
        point: PagePoint,
        passed: List<PagePoint> = emptyList(),
    ) {
        val current = drawing?.takeIf { it.target == target } ?: return
        current.points.addAll(passed + point)
    }

    /**
     * The pen lifted. [freeze] captures everything to send at this moment (or returns null for a slip,
     * keeping circling on). A valid circle turns circling off and waits [UNDO_MS] for Undo.
     */
    fun up(freeze: (target: AskTarget, points: List<PagePoint>, liftedMs: Long) -> (() -> Unit)?) {
        val drawn = drawing ?: return
        drawing = null
        val send = freeze(drawn.target, drawn.points.toList(), nowMs())
        if (send == null) {
            log("Ask circle was a slip; circling stays on")
            return
        }
        active = false
        pending = Pending(drawn, send, later(UNDO_MS, ::settle))
        log("Ask circle ready; Undo for $UNDO_MS ms")
    }

    /**
     * Like [up], when the winning [target] and [points] are known only at pen lift (as on the AI panel).
     */
    fun upAnchored(
        target: AskTarget,
        points: List<PagePoint>,
        freeze: (liftedMs: Long) -> (() -> Unit)?,
    ) {
        drawing = null
        val send = freeze(nowMs())
        if (send == null) {
            log("Ask circle was a slip; circling stays on")
            return
        }
        val anchored = CircleAskLoop(target).apply { this.points.addAll(points) }
        active = false
        pending = Pending(anchored, send, later(UNDO_MS, ::settle))
        log("Ask circle ready; Undo for $UNDO_MS ms")
    }

    /** The gesture was cancelled: drop the loop and keep circling on. */
    fun cancel() {
        drawing = null
    }

    /**
     * Undo was tapped during the [UNDO_MS] window, or a capture failed ([logged] = false): drop the
     * loop and send nothing. Returns true if a pending Ask was dropped.
     */
    fun undo(logged: Boolean = true): Boolean {
        val dropped = take() != null
        if (dropped && logged) log("Ask circle was taken back")
        return dropped
    }

    /**
     * The Undo window ended, another button was tapped, or the app went to the background: send the
     * pending Ask at once so markers and requests keep their order.
     */
    fun settle() {
        val sending = take() ?: return
        log("Ask circle goes out")
        sending.send()
    }

    private fun take() = pending.also { it?.timer?.cancel() }.also { pending = null }

    companion object {
        const val UNDO_MS = 3_000L
    }
}
