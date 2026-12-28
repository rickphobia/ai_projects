@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.scratch.AiItems
import com.rickphobia.ricknotes.core.scratch.Asks
import com.rickphobia.ricknotes.core.scratch.ItemAbout
import com.rickphobia.ricknotes.core.scratch.Lessons
import com.rickphobia.ricknotes.core.scratch.Reply
import com.rickphobia.ricknotes.core.scratch.SideTurns
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.core.session.SharedSessions
import com.rickphobia.ricknotes.rest.ReceiverKinds
import com.rickphobia.ricknotes.viewer.AiCircleEnv
import com.rickphobia.ricknotes.viewer.AiPanel
import com.rickphobia.ricknotes.viewer.AiPanelCircling
import com.rickphobia.ricknotes.viewer.AiSource
import com.rickphobia.ricknotes.viewer.AiState
import com.rickphobia.ricknotes.viewer.AskTarget
import com.rickphobia.ricknotes.viewer.CircleAsk
import com.rickphobia.ricknotes.viewer.DrawingPointerTarget
import com.rickphobia.ricknotes.viewer.ReplyShelfState
import com.rickphobia.ricknotes.viewer.ScratchPanelState
import com.rickphobia.ricknotes.viewer.ScratchView
import com.rickphobia.ricknotes.viewer.ScratchViews
import com.rickphobia.ricknotes.viewer.aiPanelCircling
import com.rickphobia.ricknotes.viewer.copyWindowWithoutLoop
import com.rickphobia.ricknotes.viewer.fingersOf
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color as ComposeColor

/**
 * AI panel Ask-by-circling on a real window: pen circles a Lesson, finger scrolls while circling
 * stays on, finger moves a live drawing while circling stays on, pen never reaches the drawing,
 * finger tap turns circling off without opening a Reply, and window copy contains no loop pixels.
 */
internal class AiPanelCircleAskOnDeviceTest : PenPageTest() {
    private var circleAsk = newCircleAsk()
    private val told = mutableListOf<Int>()

    override fun setUp() {
        super.setUp()
        circleAsk = newCircleAsk()
        told.clear()
        ReceiverKinds.known = setOf("circle", "stop", "rest")
    }

    override fun tearDown() {
        ReceiverKinds.known = null
        super.tearDown()
    }

    fun testPenCirclesLessonAndFingerScrollsWhileOn() {
        open = openPad()
        val pdf = documentFile()
        val lessonsDir = File("${pdf.path}.scratch/lessons").apply { mkdirs() }
        repeat(8) { index -> File(lessonsDir, "${1_000L + index}.md").writeText("L$index\n" + "line\n".repeat(12)) }
        val panel = panelForTest(pdf)
        val ai = makeAiState(pdf, panel)
        val env = AiCircleEnv(circleAsk, true, { open.pad }, { _, _, _, _ -> }, told::add)
        show { AiPanel(ai, panel, env) }
        waitUntil { ai.seen?.items?.isNotEmpty() == true }
        instrumentation.waitForIdleSync()

        instrumentation.runOnMainSync(circleAsk::toggle)
        window.send(MotionEvent.ACTION_DOWN, Touch(0, MotionEvent.TOOL_TYPE_FINGER, 300f, 500f))
        window.send(MotionEvent.ACTION_MOVE, Touch(0, MotionEvent.TOOL_TYPE_FINGER, 300f, 200f))
        window.send(MotionEvent.ACTION_UP, Touch(0, MotionEvent.TOOL_TYPE_FINGER, 300f, 200f))
        instrumentation.waitForIdleSync()
        assertTrue(ai.list.firstVisibleItemIndex > 0 || ai.list.firstVisibleItemScrollOffset > 0)
        assertTrue("circling stays on after finger drag", circleAsk.isActive)

        window.sendFast(
            listOf(
                Touch(0, MotionEvent.TOOL_TYPE_STYLUS, 100f, 120f),
                Touch(0, MotionEvent.TOOL_TYPE_STYLUS, 300f, 120f),
                Touch(0, MotionEvent.TOOL_TYPE_STYLUS, 300f, 260f),
                Touch(0, MotionEvent.TOOL_TYPE_STYLUS, 100f, 260f),
            ),
        )
        instrumentation.waitForIdleSync()
        assertFalse("circling turns off on lift", circleAsk.isActive)
        assertTrue("Undo window opens", circleAsk.isPending)
        assertEquals(ItemAbout.LESSON, (circleAsk.loop?.target as? AskTarget.Item)?.about?.kind)
    }

    fun testFingerMovesDrawingAndPenNeverReachesItWhileCirclingOn() {
        open = openPad()
        val seenActions = mutableListOf<Int>()
        var scrollQueries = 0
        val spy = SpyDrawingTarget(seenActions) { scrollQueries++ }
        val env = AiCircleEnv(circleAsk, true, { open.pad }, { _, _, _, _ -> }, told::add)
        show {
            val hostView = LocalView.current
            val list = rememberLazyListState()
            val circling = remember { AiPanelCircling(env, list, { emptyList() }, activity, hostView) }
            val parent = Modifier.fillMaxSize().onGloballyPositioned { circling.panelCoords = it }
            Box(parent.aiPanelCircling(env, circling)) {
                Box(Modifier.size(400.dp, 300.dp).background(ComposeColor.White).fingersOf { spy })
            }
        }
        instrumentation.runOnMainSync(circleAsk::toggle)
        instrumentation.waitForIdleSync()

        // Stylus down + move + up must NEVER reach the drawing.
        window.send(MotionEvent.ACTION_DOWN, Touch(0, MotionEvent.TOOL_TYPE_STYLUS, 150f, 150f))
        window.send(MotionEvent.ACTION_MOVE, Touch(0, MotionEvent.TOOL_TYPE_STYLUS, 250f, 200f))
        window.send(MotionEvent.ACTION_UP, Touch(0, MotionEvent.TOOL_TYPE_STYLUS, 250f, 200f))
        instrumentation.waitForIdleSync()
        assertEquals("pen never asks drawing to scroll", 0, scrollQueries)
        assertTrue("pen never sends events to drawing", seenActions.isEmpty())

        // Finger drag while circling is on MUST still move the drawing.
        instrumentation.runOnMainSync { if (!circleAsk.isActive) circleAsk.toggle() }
        window.send(MotionEvent.ACTION_DOWN, Touch(0, MotionEvent.TOOL_TYPE_FINGER, 150f, 150f))
        window.send(MotionEvent.ACTION_MOVE, Touch(0, MotionEvent.TOOL_TYPE_FINGER, 260f, 150f))
        window.send(MotionEvent.ACTION_UP, Touch(0, MotionEvent.TOOL_TYPE_FINGER, 260f, 150f))
        instrumentation.waitForIdleSync()
        assertTrue("finger ACTION_DOWN reached drawing", MotionEvent.ACTION_DOWN in seenActions)
        assertTrue("finger ACTION_MOVE reached drawing", MotionEvent.ACTION_MOVE in seenActions)
        assertTrue("circling stays on after dragging drawing", circleAsk.isActive)
    }

    fun testFingerTapOnReplyTurnsCirclingOffWithoutOpeningQuestion() {
        open = openPad()
        val pdf = documentFile()
        File("${pdf.path}.scratch/replies").apply { mkdirs() }.resolve("1-1.md").writeText("Here is the reply.")
        val q1 = open.pad.newQuestion()
        val pt = listOf(StrokePoint(10f, 10f, 0.5f, 0))
        open.pad.add(q1, Stroke(StrokeId("s1"), PageId.ofPdfPage(0), Tool.PEN, -1, 2f, 1L, pt))
        val q2 = open.pad.newQuestion()
        open.pad.saveNow()
        val panel = panelForTest(pdf).apply { selected = q2 }
        val ai = makeAiState(pdf, panel)
        val env = AiCircleEnv(circleAsk, true, { panel.held?.pad }, { _, _, _, _ -> }, told::add)
        show {
            LaunchedEffect(panel) { panel.hold() }
            AiPanel(ai, panel, env)
        }
        waitUntil { panel.held != null && ai.seen?.items?.any { it.content is Reply } == true }
        instrumentation.runOnMainSync { panel.selected = q2 }
        instrumentation.waitForIdleSync()

        instrumentation.runOnMainSync(circleAsk::toggle)
        val tap = Touch(0, MotionEvent.TOOL_TYPE_FINGER, 200f, 60f)
        window.send(MotionEvent.ACTION_DOWN, tap)
        window.send(MotionEvent.ACTION_UP, tap)
        instrumentation.waitForIdleSync()
        assertFalse("finger tap turns circling off", circleAsk.isActive)
        assertEquals("tapping Reply did not open its Question", q2, panel.selected)
    }

    fun testCopyWindowWithoutLoopHasNoLoopPixelsAndRestoresLoop() {
        var hideLoop by mutableStateOf(false)
        var area = Rect()
        var hostView: View? = null
        show {
            hostView = LocalView.current
            val placed =
                Modifier.size(200.dp, 200.dp).background(ComposeColor.Green).onGloballyPositioned { coords ->
                    val pos = coords.positionInWindow()
                    area =
                        Rect(
                            pos.x.roundToInt(),
                            pos.y.roundToInt(),
                            (pos.x + coords.size.width).roundToInt(),
                            (pos.y + coords.size.height).roundToInt(),
                        )
                }
            Box(placed) {
                if (!hideLoop) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawLine(ComposeColor.Red, Offset(10f, 10f), Offset(180f, 180f), strokeWidth = 12f)
                    }
                }
            }
        }
        instrumentation.waitForIdleSync()
        val done = CountDownLatch(1)
        var copied: Pair<Int, Int>? = null
        instrumentation.runOnMainSync {
            copyWindowWithoutLoop(activity.window, checkNotNull(hostView), area, { hideLoop = it }) { bitmap ->
                copied = bitmap?.let(::countRedAndGreen)?.also { bitmap.recycle() }
                done.countDown()
            }
        }
        assertTrue("copy completed", done.await(5, TimeUnit.SECONDS))
        val (red, green) = checkNotNull(copied) { "PixelCopy failed" }
        assertEquals("copied drawing has no loop pixels", 0, red)
        assertTrue("copied drawing keeps its background", green > 0)
        assertFalse("loop is restored after copy", hideLoop)
    }

    private fun countRedAndGreen(bitmap: Bitmap): Pair<Int, Int> {
        var red = 0
        var green = 0
        for (x in 0 until bitmap.width step 2) {
            for (y in 0 until bitmap.height step 2) {
                val pixel = bitmap.getPixel(x, y)
                if (Color.red(pixel) > 200 && Color.green(pixel) < 80) red++
                if (Color.green(pixel) > 200 && Color.red(pixel) < 80) green++
            }
        }
        return red to green
    }

    private fun makeAiState(
        pdf: File,
        panel: ScratchPanelState,
    ): AiState {
        val folder = File(checkNotNull(pdf.parentFile), "private-${System.nanoTime()}").apply { mkdirs() }
        val replies = ReplyShelfState(pdf.path, folder.toPath().resolve("replies"))
        val asks = Asks(pdf.toPath(), folder.toPath().resolve("you-asked"))
        val source = AiSource(Lessons(pdf.toPath()), asks, AiItems(folder.toPath().resolve("ai-panel.json")))
        return AiState(panel, replies, source, SideTurns(), { false }).also {
            runBlocking {
                panel.toggleAi()
                it.look(null)
            }
        }
    }

    private fun panelForTest(pdf: File) =
        ScratchPanelState(pdf.path, 0, SharedSessions({ it.pad }, { it() }), SaveThread, NoViews)

    private fun newCircleAsk() = CircleAsk(log = {}, later = { _, _ -> Scheduled {} }, nowMs = { 1_000L })

    private object NoViews : ScratchViews {
        override fun load(
            path: String,
            pane: Int,
        ) = null

        override fun save(
            path: String,
            pane: Int,
            view: ScratchView,
        ) = Unit
    }

    private class SpyDrawingTarget(
        private val actions: MutableList<Int>,
        private val onScrollQuery: () -> Unit,
    ) : DrawingPointerTarget {
        override fun askMayScroll(
            x: Float,
            y: Float,
            answer: (Boolean) -> Unit,
        ) {
            onScrollQuery()
            answer(false)
        }

        override fun finger(
            action: Int,
            downMs: Long,
            atMs: Long,
            x: Float,
            y: Float,
        ) {
            actions.add(action)
        }
    }
}
