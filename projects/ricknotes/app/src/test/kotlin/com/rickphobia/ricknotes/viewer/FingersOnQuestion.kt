package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.scratch.AskedLink
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.core.touch.FingerGestures
import com.rickphobia.ricknotes.core.touch.PointerKind
import com.rickphobia.ricknotes.core.touch.TouchAction
import com.rickphobia.ricknotes.core.touch.TouchEvent
import com.rickphobia.ricknotes.core.touch.TouchInterpreter
import com.rickphobia.ricknotes.core.touch.TouchPhase
import com.rickphobia.ricknotes.core.touch.TouchThresholds
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/** Puts fingers on a Question, from their touches on, and says what came of them. */
abstract class FingersOnQuestion {
    @get:Rule val temp = TemporaryFolder()
    private val clock =
        object : Clock {
            override fun nowMs() = 1L

            override fun schedule(
                delayMs: Long,
                task: () -> Unit,
            ) = Scheduled {}
        }
    private val pad by lazy { ScratchPad.open(temp.newFile("Week 1.pdf").toPath(), clock) }

    /** What the Question answers, if anything. Set it before the first touch. */
    protected var asked: AskedLink? = null
    private val number by lazy { asked?.let(pad::ask) ?: pad.newQuestion() }
    private val scrolls = QuestionScrolls()
    protected var gestures = FingerGestures()
    private val touch by lazy {
        TouchInterpreter(ShownQuestion(1, gestures = gestures).tapGestures, TouchThresholds(), PX_PER_MM)
    }
    internal val taps = mutableListOf<TouchAction>()
    protected val turns = mutableListOf<Int>()
    protected var locked = false
    protected var nowMs = 0L
    protected var contactPx = 0f
    private val fingers by lazy {
        val bands = QuestionBands(pad, number, scrolls).apply { resize(WIDTH_PX, HEIGHT_PX) }
        QuestionFingers(bands, PX_PER_MM, { locked }, turns::add)
    }
    internal val place get() = scrolls[number]
    internal val askedPlace get() = scrolls.asked[number]

    @Before
    fun startAtThePanelsWidth() = assertEquals(QuestionPlace(), scrolls[1])

    /** Spreads two fingers about the middle of the view until the page is at [zoom], then lifts them. */
    protected fun pinchTo(zoom: Float) {
        val times = zoom / place.zoom
        down(1, 500f, 300f)
        down(2, 700f, 300f)
        // Past the point where a pinch starts to zoom, and back.
        move(2, 1000f, 300f)
        move(2, 500f + 200f * times, 300f)
        up(2, 500f + 200f * times, 300f)
        up(1, 500f, 300f)
        nowMs += LONG_AFTER_MS
    }

    protected fun twoFingersUp() {
        down(1, 500f, 500f)
        down(2, 700f, 500f)
        move(1, 500f, 400f)
        move(2, 700f, 400f)
        up(1, 500f, 400f)
        up(2, 700f, 400f)
    }

    protected fun swipe(
        from: Float,
        to: Float,
    ) {
        down(1, from, 400f)
        move(1, (from + to) / 2, 400f)
        up(1, to, 400f)
    }

    protected fun down(
        id: Int,
        x: Float,
        y: Float,
    ) = event(id, PointerKind.FINGER, TouchPhase.DOWN, x, y)

    protected fun move(
        id: Int,
        x: Float,
        y: Float,
    ) = event(id, PointerKind.FINGER, TouchPhase.MOVE, x, y)

    protected fun up(
        id: Int,
        x: Float,
        y: Float,
    ) = event(id, PointerKind.FINGER, TouchPhase.UP, x, y)

    // As the Question's view does with each touch.
    protected fun event(
        id: Int,
        kind: PointerKind,
        phase: TouchPhase,
        x: Float,
        y: Float,
    ) {
        nowMs += FRAME_MS
        val event = TouchEvent(id, kind, phase, x, y, 1f, contactPx, nowMs)
        if (event.penComes) fingers.penCame()
        val action = touch.handle(event)
        if (action == TouchAction.Undo || action == TouchAction.Redo) taps += action
        fingers.handle(action, event)
    }

    protected fun tap(vararg ids: Int) {
        for (id in ids) down(id, 300f + 200f * id, 300f)
        for (id in ids) up(id, 300f + 200f * id, 300f)
        nowMs += LONG_AFTER_MS
    }

    protected companion object {
        const val PX_PER_MM = 10f
        const val FRAME_MS = 8L
        const val LONG_AFTER_MS = 1_000L
        const val TOLERANCE = 0.02f

        // Two pixels a point at the panel's width.
        const val WIDTH_PX = Paper.WIDTH_PT * 2
        const val HEIGHT_PX = 600
    }
}
