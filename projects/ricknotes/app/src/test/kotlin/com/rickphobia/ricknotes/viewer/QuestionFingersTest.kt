package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.Paper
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
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Fingers on a Question, from their touches on. */
class QuestionFingersTest {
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
    private val number by lazy { pad.newQuestion() }
    private val scrolls = QuestionScrolls()
    private var gestures = FingerGestures()
    private val touch by lazy {
        TouchInterpreter(ShownQuestion(1, gestures = gestures).tapGestures, TouchThresholds(), PX_PER_MM)
    }
    private val taps = mutableListOf<TouchAction>()
    private val turns = mutableListOf<Int>()
    private var locked = false
    private var nowMs = 0L
    private var contactPx = 0f
    private val fingers by lazy {
        val scroll = QuestionScroll(pad, number, scrolls).apply { resize(WIDTH_PX, HEIGHT_PX) }
        QuestionFingers(scroll, PX_PER_MM, { locked }, turns::add)
    }
    private val place get() = scrolls[number]

    @Before
    fun startAtThePanelsWidth() = assertEquals(QuestionPlace(), place)

    @Test
    fun `a swipe turns to the next Question or the one before, at the panel's width and below`() {
        swipe(from = 800f, to = 500f)
        swipe(from = 500f, to = 800f)
        assertEquals(listOf(1, -1), turns)
        pinchTo(0.5f)
        swipe(from = 800f, to = 500f)
        assertEquals(listOf(1, -1, 1), turns)
    }

    @Test
    fun `on a wide page one finger moves it both ways and turns nothing`() {
        pinchTo(2f)
        val before = place
        down(1, 800f, 400f)
        move(1, 500f, 350f)
        up(1, 500f, 350f)
        assertEquals(before.leftPt + 300f / 4, place.leftPt, TOLERANCE)
        assertEquals(before.topPt + 50f / 4, place.topPt, TOLERANCE)
        // Not at the page's edge either.
        repeat(5) { swipe(from = 1100f, to = 100f) }
        repeat(9) { swipe(from = 100f, to = 1100f) }
        assertEquals(0f, place.leftPt, TOLERANCE)
        assertEquals(emptyList<Int>(), turns)
    }

    @Test
    fun `a pinch that ends near the panel's width settles on it, and a swipe works right after`() {
        pinchTo(1.04f)
        assertEquals(1f, place.zoom)
        assertEquals(0f, place.leftPt)
        swipe(from = 800f, to = 500f)
        assertEquals(listOf(1), turns)
        pinchTo(1.06f)
        assertEquals(1.06f, place.zoom, TOLERANCE)
        swipe(from = 800f, to = 500f)
        assertEquals(listOf(1), turns)
    }

    @Test
    fun `a pinch from below settles too`() {
        pinchTo(0.96f)
        assertEquals(1f, place.zoom)
        pinchTo(0.94f)
        assertEquals(0.94f, place.zoom, TOLERANCE)
    }

    @Test
    fun `with the zoom locked two fingers only move the page`() {
        locked = true
        pinchTo(2f)
        assertEquals(1f, place.zoom)
        twoFingersUp()
        assertEquals(50f, place.topPt, TOLERANCE)
        assertEquals(emptyList<Int>(), turns)
    }

    @Test
    fun `two fingers that move sideways together turn nothing, and the last one down scrolls on`() {
        down(1, 700f, 400f)
        down(2, 900f, 400f)
        move(1, 400f, 400f)
        move(2, 600f, 400f)
        up(2, 600f, 400f)
        move(1, 400f, 300f)
        up(1, 400f, 300f)
        assertEquals(50f, place.topPt, TOLERANCE)
        assertEquals(emptyList<Int>(), turns)
    }

    @Test
    fun `a two-finger tap moves and zooms nothing`() {
        pinchTo(2f)
        val before = place
        down(1, 700f, 400f)
        down(2, 900f, 400f)
        up(1, 700f, 400f)
        up(2, 900f, 400f)
        assertEquals(before, place)
    }

    @Test
    fun `a pen that comes during a pinch stops it, and the fingers left do nothing until they lift`() {
        down(1, 500f, 400f)
        down(2, 700f, 400f)
        move(2, 908f, 400f)
        assertEquals(2.04f, place.zoom, TOLERANCE)
        val before = place
        event(9, PointerKind.PEN, TouchPhase.DOWN, 300f, 300f)
        move(2, 1100f, 500f)
        event(9, PointerKind.PEN, TouchPhase.UP, 300f, 300f)
        nowMs += LONG_AFTER_MS
        move(2, 800f, 200f)
        up(2, 800f, 200f)
        up(1, 500f, 400f)
        assertEquals(before, place)
        twoFingersUp()
        assertEquals(before.topPt + 100f / (2 * before.zoom), place.topPt, TOLERANCE)
    }

    @Test
    fun `a pinch the pen cuts short near the panel's width settles too`() {
        down(1, 500f, 400f)
        down(2, 700f, 400f)
        move(2, 800f, 400f)
        move(2, 704f, 400f)
        assertEquals(1.02f, place.zoom, TOLERANCE)
        event(9, PointerKind.PEN, TouchPhase.HOVER, 300f, 300f)
        assertEquals(1f, place.zoom)
    }

    @Test
    fun `a palm beside a pinch changes nothing`() {
        down(1, 500f, 400f)
        down(2, 700f, 400f)
        contactPx = 25 * PX_PER_MM
        down(3, 1000f, 580f)
        move(3, 900f, 500f)
        contactPx = 0f
        assertEquals(QuestionPlace(), place)
        move(2, 900f, 400f)
        assertEquals(2f, place.zoom, TOLERANCE)
    }

    @Test
    fun `with the switches off a tap does nothing`() {
        tap(1, 2)
        tap(1, 2, 3)
        assertEquals(emptyList<TouchAction>(), taps)
    }

    @Test
    fun `each tap has its own switch, and moves and turns nothing`() {
        gestures = FingerGestures(twoFingerTapUndo = true)
        tap(1, 2)
        tap(1, 2, 3)
        assertEquals(listOf<TouchAction>(TouchAction.Undo), taps)
        assertEquals(QuestionPlace(), place)
        assertEquals(emptyList<Int>(), turns)
    }

    @Test
    fun `a three-finger tap redoes`() {
        gestures = FingerGestures(threeFingerTapRedo = true)
        tap(1, 2, 3)
        tap(1, 2)
        assertEquals(listOf<TouchAction>(TouchAction.Redo), taps)
    }

    @Test
    fun `a pinch or two fingers that move are no tap`() {
        gestures = BOTH
        pinchTo(2f)
        twoFingersUp()
        assertEquals(emptyList<TouchAction>(), taps)
    }

    @Test
    fun `a finger beside a palm, or two while the pen is near, are no tap`() {
        gestures = BOTH
        contactPx = 25 * PX_PER_MM
        down(5, 1000f, 580f)
        contactPx = 0f
        down(1, 500f, 300f)
        up(1, 500f, 300f)
        up(5, 1000f, 580f)
        nowMs += LONG_AFTER_MS
        event(9, PointerKind.PEN, TouchPhase.HOVER, 300f, 300f)
        tap(1, 2)
        assertEquals(emptyList<TouchAction>(), taps)
    }

    @Test
    fun `after a tap a swipe still turns, and with Finger erase on too`() {
        gestures = BOTH.copy(fingerErase = true)
        tap(1, 2)
        swipe(from = 800f, to = 500f)
        assertEquals(listOf<TouchAction>(TouchAction.Undo), taps)
        assertEquals(listOf(1), turns)
    }

    private fun tap(vararg ids: Int) {
        for (id in ids) down(id, 300f + 200f * id, 300f)
        for (id in ids) up(id, 300f + 200f * id, 300f)
        nowMs += LONG_AFTER_MS
    }

    /** Spreads two fingers about the middle of the view until the page is at [zoom], then lifts them. */
    private fun pinchTo(zoom: Float) {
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

    private fun twoFingersUp() {
        down(1, 500f, 500f)
        down(2, 700f, 500f)
        move(1, 500f, 400f)
        move(2, 700f, 400f)
        up(1, 500f, 400f)
        up(2, 700f, 400f)
    }

    private fun swipe(
        from: Float,
        to: Float,
    ) {
        down(1, from, 400f)
        move(1, (from + to) / 2, 400f)
        up(1, to, 400f)
    }

    private fun down(
        id: Int,
        x: Float,
        y: Float,
    ) = event(id, PointerKind.FINGER, TouchPhase.DOWN, x, y)

    private fun move(
        id: Int,
        x: Float,
        y: Float,
    ) = event(id, PointerKind.FINGER, TouchPhase.MOVE, x, y)

    private fun up(
        id: Int,
        x: Float,
        y: Float,
    ) = event(id, PointerKind.FINGER, TouchPhase.UP, x, y)

    // As the Question's view does with each touch.
    private fun event(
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

    private companion object {
        val BOTH = FingerGestures(twoFingerTapUndo = true, threeFingerTapRedo = true)
        const val PX_PER_MM = 10f
        const val FRAME_MS = 8L
        const val LONG_AFTER_MS = 1_000L
        const val TOLERANCE = 0.02f

        // Two pixels a point at the panel's width.
        const val WIDTH_PX = Paper.WIDTH_PT * 2
        const val HEIGHT_PX = 600
    }
}
