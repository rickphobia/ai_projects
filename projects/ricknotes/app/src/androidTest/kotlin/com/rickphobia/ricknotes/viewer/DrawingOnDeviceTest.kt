package com.rickphobia.ricknotes.viewer

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import com.rickphobia.ricknotes.core.layout.Layout
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.ink.Touch
import com.rickphobia.ricknotes.ink.WindowTouches
import com.rickphobia.ricknotes.ink.pointerAction
import com.rickphobia.ricknotes.panes.PaneScreenTestCase
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

// Runs on Android because only its web view shows a page, and only a real window says whose a drag is.
class DrawingOnDeviceTest : PaneScreenTestCase() {
    fun testAFingerOnTheMachineMovesItAndBesideItScrolls() =
        withDrawing(MACHINE) {
            val before = top()
            drag(fromY = MACHINE_Y, byY = -DRAG_PX)
            assertTrue("the machine moved", number("moved") > DRAG_PX / 4)
            assertEquals("the panel stayed", before, top())
            js("moved = 0")
            drag(fromY = BESIDE_Y, byY = -DRAG_PX)
            assertEquals("the machine stayed", 0, number("moved"))
            assertTrue("the panel went from $before to ${top()}", top() < before - DRAG_PX / 2)
        }

    fun testASidewaysDragBesideItStaysWithThePage() =
        withDrawing(MACHINE) {
            val before = top()
            drag(fromY = SLIDER_Y, byX = DRAG_PX, byY = DRAG_PX / 4)
            assertTrue("the slider moved", number("slid") > DRAG_PX / 4)
            assertEquals(before, top())
        }

    fun testThePenWritesWhileAFingerHoldsTheMachineWhicheverLandsFirst() =
        withDrawing(MACHINE) {
            val session = checkNotNull(InkSessions.session(File(folder, FIRST)))
            val touches = WindowTouches(instrumentation, activity)
            for ((round, fingerFirst) in listOf(true, false).withIndex()) {
                js("moved = 0")
                val before = top()
                val finger = { part: Float ->
                    onDrawing(MACHINE_Y, byY = -DRAG_PX * part).copy(id = if (fingerFirst) 0 else 1)
                }
                val y = activity.window.decorView.height * (HIGH + round * LOWER)
                val pen = { part: Float ->
                    val x = activity.window.decorView.width * RIGHT_SIDE + PEN_PX * part
                    Touch(if (fingerFirst) 1 else 0, MotionEvent.TOOL_TYPE_STYLUS, x, y)
                }
                val both = { part: Float ->
                    if (fingerFirst) arrayOf(finger(part), pen(part)) else arrayOf(pen(part), finger(part))
                }
                touches.send(MotionEvent.ACTION_DOWN, both(0f).first())
                touches.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, 1), *both(0f))
                for (step in 1..STEPS) touches.send(MotionEvent.ACTION_MOVE, *both(step.toFloat() / STEPS))
                touches.send(pointerAction(MotionEvent.ACTION_POINTER_UP, 1), *both(1f))
                touches.send(MotionEvent.ACTION_UP, both(1f).first())
                SystemClock.sleep(SETTLE_MS)
                val how = if (fingerFirst) "finger first" else "pen first"
                assertTrue("$how: the machine moved ${number("moved")}", number("moved") > DRAG_PX / 4)
                assertEquals("$how: the panel stayed", before, top())
                assertEquals("$how: strokes", round + 1, session.strokes.size)
                val stroke = session.strokes.last()
                assertTrue(
                    "$how: a whole stroke",
                    stroke.points.maxOf { it.x } - stroke.points.minOf { it.x } > PEN_PX / 8,
                )
            }
        }

    fun testThePageReachesNothing() {
        // A port for each way out, so a failure names the way.
        val asked = CopyOnWriteArrayList<String>()
        val servers = WAYS_OUT.associateWith { ServerSocket(0, 5, InetAddress.getByName(HOST)) }
        val calls = CALLS.associateWith { DatagramSocket(0, InetAddress.getByName(HOST)) }
        for ((way, server) in servers) {
            thread { runCatching { while (true) server.accept().use { asked.add(way) } } }
        }
        for ((way, socket) in calls) {
            thread { runCatching { socket.receive(DatagramPacket(ByteArray(1), 1)).also { asked.add(way) } } }
        }
        val ports = servers.mapValues { it.value.localPort } + calls.mapValues { it.value.localPort }
        try {
            withDrawing(probing(ports.mapValues { "$HOST:${it.value}" })) {
                SystemClock.sleep(PROBE_MS)
                assertEquals("each way out was tried", "\"tried\"", js("window.name"))
                assertEquals("nothing got out", emptyList<String>(), asked.distinct())
                assertEquals(
                    "\"none\"",
                    js("(() => { try { localStorage.a = 1; return 'some' } catch (e) { return 'none' } })()"),
                )
                assertEquals("no file was read", "\"\"", js("document.title"))
                assertEquals("still the drawing", "\"https://drawing.invalid/\"", js("location.href"))
            }
        } finally {
            servers.values.forEach { it.close() }
            calls.values.forEach { it.close() }
        }
    }

    fun testUntilThePageIsDrawnTheStillStaysAndScrolls() =
        withDrawing(SLOW, words = "line\n".repeat(LINES / 4), loaded = false) {
            val before = top()
            SystemClock.sleep(SLOW_MS / 3)
            assertEquals("the still is there", before, top())
            drag(fromY = 200f, byY = -DRAG_PX)
            val scrolled = top()
            assertTrue("the panel went from $before to $scrolled", scrolled < before - DRAG_PX / 2)
            waitFor<Any>("the page under its words") { true.takeIf { top() > scrolled } }
            assertEquals("\"complete\"", js("document.readyState"))
        }

    fun testThePageIsNotDrawnWhileThePenWritesBesideIt() = notDrawnUnderThePen { open(FIRST, TOP) }

    fun testThePageIsNotDrawnWhileThePenWritesInTheOtherPane() =
        notDrawnUnderThePen { open(FIRST, TOP).split().open(SECOND, TOP).focus(0) }

    private fun notDrawnUnderThePen(opened: Layout.() -> Layout) =
        withDrawing(MACHINE, loaded = false, opened = opened) {
            val touches = WindowTouches(instrumentation, activity)
            val window = activity.window.decorView
            val pen =
                Touch(0, MotionEvent.TOOL_TYPE_STYLUS, window.width * RIGHT_SIDE + PEN_PX, window.height * HIGH)
            val before = top()
            touches.send(MotionEvent.ACTION_DOWN, pen)
            waitFor<Any>("the page loaded") { true.takeIf { js("document.readyState") == "\"complete\"" } }
            SystemClock.sleep(SETTLE_MS)
            assertEquals("still not drawn", before, top())
            assertEquals(View.INVISIBLE, checkNotNull(drawing()).visibility)
            touches.send(MotionEvent.ACTION_UP, pen)
            waitFor<Any>("the page under its words") { true.takeIf { top() > before } }
        }

    fun testAPageThatCrashesLeavesThePictureAndTheApp() =
        withDrawing(MACHINE) {
            val page = checkNotNull(drawing())
            instrumentation.runOnMainSync { page.loadUrl("chrome://crash") }
            waitFor<Any>("the words instead of the page") { find(WORDS).takeIf { drawing() == null } }
        }

    fun testAPageThatHangsLeavesThePictureAndTheApp() =
        withDrawing(MACHINE) {
            val page = checkNotNull(drawing())
            instrumentation.runOnMainSync { page.evaluateJavascript("for(;;);", null) }
            // Android tells a page hangs only once a touch goes unanswered.
            drag(fromY = MACHINE_Y, byY = -DRAG_PX)
            waitFor<Any>("the words instead of the page", HANG_MS) { find(WORDS).takeIf { drawing() == null } }
        }

    fun testTheMachineStaysAsItIsWhenTheSyncBringsTheSamePage() =
        withDrawing(MACHINE) {
            js("moved = 77")
            val file = File(folder, "$FIRST.scratch/lessons/1000.html")
            assertTrue(file.setLastModified(file.lastModified() + 5_000))
            SystemClock.sleep(2 * SETTLE_MS)
            assertEquals(77, number("moved"))
        }

    // --- the screen

    private fun withDrawing(
        page: String,
        words: String = WORDS,
        loaded: Boolean = true,
        opened: Layout.() -> Layout = { open(FIRST, TOP) },
        test: () -> Unit,
    ) {
        val lessons = File(folder, "$FIRST.scratch/lessons").apply { mkdirs() }
        File(lessons, "1000.md").writeText(words)
        File(lessons, "1000.html").writeText(page)
        // Something under it, so the panel has somewhere to scroll to.
        File(lessons, "2000.md").writeText("line\n".repeat(LINES))
        onPanes(opened) {
            val toggle = button("AI")
            assertTrue(toggle.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            waitFor<Any>("the page") {
                drawing()?.takeIf { !loaded || (it.height > 0 && js("document.readyState") == "\"complete\"") }
            }
            if (loaded) SystemClock.sleep(SETTLE_MS)
            test()
            assertTrue(button("AI").performAction(AccessibilityNodeInfo.ACTION_CLICK))
            waitFor<Any>("the page gone") { true.takeIf { drawing() == null } }
        }
    }

    private fun drawing(): DrawingView? {
        val views = CompletableFuture<DrawingView?>()
        instrumentation.runOnMainSync {
            views.complete(all(activity.window.decorView).filterIsInstance<DrawingView>().firstOrNull())
        }
        return views.get()
    }

    private fun all(view: View): Sequence<View> =
        sequenceOf(view) +
            if (view is ViewGroup) {
                (0 until view.childCount)
                    .asSequence()
                    .map(
                        view::getChildAt,
                    ).flatMap(::all)
            } else {
                emptySequence()
            }

    private fun top() = IntArray(2).also { checkNotNull(drawing()).getLocationInWindow(it) }[1]

    private fun js(script: String): String {
        val answer = CompletableFuture<String>()
        val view = checkNotNull(drawing())
        instrumentation.runOnMainSync { view.evaluateJavascript(script, answer::complete) }
        return answer.get(ANSWER_S, TimeUnit.SECONDS)
    }

    private fun number(name: String) = js("Math.round($name)").toInt()

    private fun onDrawing(
        y: Float,
        byY: Float = 0f,
    ): Touch {
        val at = IntArray(2).also { checkNotNull(drawing()).getLocationInWindow(it) }
        val density = activity.resources.displayMetrics.density
        return Touch(0, MotionEvent.TOOL_TYPE_FINGER, at[0] + X * density, at[1] + y * density + byY)
    }

    private fun drag(
        fromY: Float,
        byX: Float = 0f,
        byY: Float,
    ) {
        val touches = WindowTouches(instrumentation, activity)
        val start = onDrawing(fromY)
        val finger = { part: Float -> start.copy(x = start.x + byX * part, y = start.y + byY * part) }
        touches.send(MotionEvent.ACTION_DOWN, finger(0f))
        for (step in 1..STEPS) touches.send(MotionEvent.ACTION_MOVE, finger(step.toFloat() / STEPS))
        touches.send(MotionEvent.ACTION_UP, finger(1f))
        SystemClock.sleep(SETTLE_MS)
    }

    private fun <T : Any> waitFor(
        what: String,
        waitMs: Long = WAIT_MS,
        look: () -> T?,
    ): T {
        val deadline = SystemClock.uptimeMillis() + waitMs
        while (SystemClock.uptimeMillis() < deadline) {
            look()?.let { return it }
            SystemClock.sleep(POLL_MS)
        }
        throw AssertionError("never saw $what")
    }

    private companion object {
        const val WORDS = "Pull the bar."
        const val LINES = 200
        const val STEPS = 20
        const val DRAG_PX = 300f
        const val PEN_PX = 300f
        const val RIGHT_SIDE = 0.6f
        const val HIGH = 0.4f
        const val LOWER = 0.1f
        const val WAIT_MS = 10_000L
        const val HANG_MS = 40_000L
        const val POLL_MS = 100L
        const val PROBE_MS = 4_000L
        const val ANSWER_S = 10L

        // Places on the page below, in its own units.
        const val X = 60f
        const val MACHINE_Y = 260f
        const val BESIDE_Y = 420f
        const val SLIDER_Y = 340f
    }
}
