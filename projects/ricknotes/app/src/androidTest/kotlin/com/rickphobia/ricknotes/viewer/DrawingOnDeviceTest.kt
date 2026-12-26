package com.rickphobia.ricknotes.viewer

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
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
                assertEquals("still the drawing", "\"https://drawing.invalid/\"", js("location.href"))
            }
        } finally {
            servers.values.forEach { it.close() }
            calls.values.forEach { it.close() }
        }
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
        test: () -> Unit,
    ) {
        val lessons = File(folder, "$FIRST.scratch/lessons").apply { mkdirs() }
        File(lessons, "1000.md").writeText(WORDS)
        File(lessons, "1000.html").writeText(page)
        // Something under it, so the panel has somewhere to scroll to.
        File(lessons, "2000.md").writeText("line\n".repeat(LINES))
        onPanes {
            val toggle = button("AI")
            assertTrue(toggle.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            waitFor<Any>(
                "the page",
            ) { drawing()?.takeIf { it.height > 0 && js("document.readyState") == "\"complete\"" } }
            SystemClock.sleep(SETTLE_MS)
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

        // A part that moves like the first real drawing's, a slider, and room beside them.
        val MACHINE =
            """
            <!doctype html><meta name="viewport" content="width=device-width"><style>body{margin:0}</style>
            <div style="height:100px"></div>
            <div id="part" style="height:200px;background:#47c;touch-action:none"></div>
            <input id="slider" type="range" max="1000" value="0"
              style="display:block;width:100%;height:80px;margin:0;touch-action:pan-y">
            <div style="height:900px;touch-action:pan-y">beside it</div>
            <script>
            var moved = 0, slid = 0, from = null;
            part.addEventListener("pointerdown", (e) => { from = e.clientY; part.setPointerCapture(e.pointerId) });
            part.addEventListener("pointermove", (e) => { if (from !== null) moved = Math.abs(e.clientY - from) });
            for (const n of ["pointerup", "pointercancel"]) part.addEventListener(n, () => { from = null });
            slider.addEventListener("input", () => { slid = +slider.value });
            </script></html>
            """.trimIndent()

        const val HOST = "127.0.0.1"
        val WAYS_OUT =
            listOf(
                "img",
                "css",
                "js",
                "frame",
                "form",
                "preconnect",
                "late preconnect",
                "fetch",
                "beacon",
                "socket",
                "events",
                "window",
                "turn",
                "away",
            )

        val CALLS = listOf("call", "call from a frame")

        fun probing(to: Map<String, String>) =
            """
            <!doctype html><p>out</p><img src="http://${to["img"]}/"><link rel="stylesheet" href="http://${to["css"]}/">
            <link rel="preconnect" href="http://${to["preconnect"]}"><script src="http://${to["js"]}/"></script>
            <iframe src="http://${to["frame"]}/"></iframe>
            <form id="f" action="http://${to["form"]}/" method="post"></form>
            <script>
            const go = (f) => { try { f() } catch (e) {} };
            const call = (urls, from = window) => {
              const c = new from.RTCPeerConnection({ iceServers: [{ urls, username: "a", credential: "b" }] });
              c.createDataChannel("x");
              c.createOffer().then((o) => c.setLocalDescription(o)).catch(() => {});
            };
            go(() => {
              const l = document.createElement("link");
              l.rel = "preconnect"; l.href = "http://${to["late preconnect"]}"; document.head.append(l);
            });
            go(() => fetch("http://${to["fetch"]}/", { mode: "no-cors" }).catch(() => {}));
            go(() => navigator.sendBeacon("http://${to["beacon"]}/", "x"));
            go(() => new WebSocket("ws://${to["socket"]}/"));
            go(() => new EventSource("http://${to["events"]}/"));
            go(() => f.submit());
            go(() => window.open("http://${to["window"]}/"));
            go(() => call("turn:${to["turn"]}?transport=tcp"));
            go(() => call("stun:${to["call"]}"));
            go(() => {
              const frame = document.createElement("iframe");
              document.documentElement.append(frame);
              call("stun:${to["call from a frame"]}", frame.contentWindow);
            });
            go(() => fetch("file:///system/etc/hosts").then(() => { document.title = "read" }).catch(() => {}));
            setTimeout(() => { window.name = "tried"; go(() => { location.href = "http://${to["away"]}/" }) }, 500);
            </script></html>
            """.trimIndent()
    }
}
