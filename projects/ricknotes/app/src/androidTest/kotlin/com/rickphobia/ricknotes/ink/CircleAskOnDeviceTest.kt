@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.graphics.createBitmap
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.scratch.Question
import com.rickphobia.ricknotes.core.scratch.askQuestion
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.snip.toPng
import com.rickphobia.ricknotes.viewer.AskCircling
import com.rickphobia.ricknotes.viewer.CircleAsk
import com.rickphobia.ricknotes.viewer.OpenPad
import com.rickphobia.ricknotes.viewer.PagePart
import com.rickphobia.ricknotes.viewer.QuestionPage
import com.rickphobia.ricknotes.viewer.QuestionScrolls
import com.rickphobia.ricknotes.viewer.ShownQuestion
import com.rickphobia.ricknotes.viewer.cropBounds
import com.rickphobia.ricknotes.viewer.cutPicture
import java.io.File

/**
 * Ask-by-circling on a real Document page and Question: circling without ink then writing, finger
 * drag scrolling while circling stays on, finger tap turning circling off, Undo leaving no file,
 * updating enabled state after composition, and the four-sided picture cut.
 */
internal class CircleAskOnDeviceTest : PenPageTest() {
    private var circleAsk = newCircleAsk()
    private var frozenBox: PageRect? = null
    private var frozenQuestion: Question? = null
    private var sentCount = 0

    @Volatile
    private var composedCanAsk = false

    override fun setUp() {
        super.setUp()
        circleAsk = newCircleAsk()
        frozenBox = null
        frozenQuestion = null
        sentCount = 0
        composedCanAsk = false
    }

    fun testCircleOnBlankPageThenPenWrites() {
        val pdf = documentFile()
        ink = DocumentInk.open(pdf, pageCount = 1)
        val ask =
            AskCircling<PageId>(circleAsk) { _, box, _ ->
                frozenBox = box
                { sentCount++ }
            }
        try {
            show { InkLayer(ink, { listOf(FULL_SIZE) }, scrolled, InkInput({ penMode }, gestures, ask)) }
            instrumentation.runOnMainSync(circleAsk::toggle)
            window.sendFast(ROUND_WRITTEN)
            assertFalse("circling turns off on lift", circleAsk.isActive)
            assertTrue("Undo window opens", circleAsk.isPending)
            assertNotNull("loop stays drawn", circleAsk.loop)
            assertEquals(PageRect(450f, WRITTEN_Y - 50f, 950f, WRITTEN_Y + 50f), frozenBox)
            assertTrue("circle writes no ink", ink.snapshot().strokes.isEmpty())

            write()
            waitUntil { ink.snapshot().strokes.size == 1 }
            assertEquals("next pen stroke writes", 1, ink.snapshot().strokes.size)
        } finally {
            instrumentation.runOnMainSync(ink::close)
            waitUntil { !InkSessions.isOpen(pdf) }
        }
    }

    fun testFingerDragScrollsAndCirclingStaysOnPage() {
        val pdf = documentFile()
        ink = DocumentInk.open(pdf, pageCount = 1)
        val ask = AskCircling<PageId>(circleAsk)
        try {
            show { InkLayer(ink, { listOf(FULL_SIZE) }, scrolled, InkInput({ penMode }, gestures, ask)) }
            instrumentation.runOnMainSync(circleAsk::toggle)
            window.send(MotionEvent.ACTION_DOWN, finger(300f, 300f))
            window.send(MotionEvent.ACTION_MOVE, finger(300f, 500f))
            window.send(MotionEvent.ACTION_UP, finger(300f, 500f))
            assertTrue("finger drag scrolled", scrolled.byPx != 0f)
            assertTrue("circling stays on", circleAsk.isActive)
        } finally {
            instrumentation.runOnMainSync(ink::close)
            waitUntil { !InkSessions.isOpen(pdf) }
        }
    }

    fun testFingerTapTurnsCirclingOffOnPage() {
        val pdf = documentFile()
        ink = DocumentInk.open(pdf, pageCount = 1)
        val ask = AskCircling<PageId>(circleAsk)
        try {
            show { InkLayer(ink, { listOf(FULL_SIZE) }, scrolled, InkInput({ penMode }, gestures, ask)) }
            instrumentation.runOnMainSync(circleAsk::toggle)
            val touch = finger(300f, 300f)
            window.send(MotionEvent.ACTION_DOWN, touch)
            window.send(MotionEvent.ACTION_UP, touch)
            assertFalse("finger tap turns circling off", circleAsk.isActive)
        } finally {
            instrumentation.runOnMainSync(ink::close)
            waitUntil { !InkSessions.isOpen(pdf) }
        }
    }

    fun testPenWritesWhenAskDisabledThenCirclesOnceEnabled() {
        var enabled by mutableStateOf(false)
        val pdf = documentFile()
        ink = DocumentInk.open(pdf, pageCount = 1)
        try {
            show {
                // Captured by value so InkLayer must read the updated AskCircling rather than its factory copy.
                val canAsk = enabled
                SideEffect { composedCanAsk = canAsk }
                val ask =
                    AskCircling<PageId>(circleAsk, enabled = { canAsk }) { _, box, _ ->
                        frozenBox = box
                        { sentCount++ }
                    }
                InkLayer(ink, { listOf(FULL_SIZE) }, scrolled, InkInput({ penMode }, gestures, ask))
            }
            instrumentation.runOnMainSync(circleAsk::toggle)
            write()
            waitUntil { ink.snapshot().strokes.size == 1 }
            assertTrue("circling stays on for the other Pane", circleAsk.isActive)

            val tap = finger(300f, 300f)
            window.send(MotionEvent.ACTION_DOWN, tap)
            window.send(MotionEvent.ACTION_UP, tap)
            assertTrue("finger tap does not turn off the other Pane's circling", circleAsk.isActive)

            instrumentation.runOnMainSync { enabled = true }
            // waitForIdleSync does not wait for Compose's next frame, so pen could land while canAsk is still false.
            waitUntil { composedCanAsk }
            assertTrue("canAsk recomposed as true", composedCanAsk)
            window.sendFast(ROUND_WRITTEN)
            assertFalse("circling turns off on lift once enabled", circleAsk.isActive)
            assertEquals("circle adds no ink", 1, ink.snapshot().strokes.size)
            assertNotNull("circle captured once enabled", frozenBox)
        } finally {
            instrumentation.runOnMainSync(ink::close)
            waitUntil { !InkSessions.isOpen(pdf) }
        }
    }

    fun testCircleOnBlankQuestionThenPenWrites() {
        open = openPad()
        question = open.pad.newQuestion()
        scrolls = QuestionScrolls()
        val ask =
            AskCircling<Question>(circleAsk) { frozen, box, _ ->
                frozenQuestion = frozen
                frozenBox = box
                { sentCount++ }
            }
        show {
            QuestionPage(open, ShownQuestion(question, gestures = gestures, ask = ask), scrolls, { penMode }) {}
        }
        instrumentation.runOnMainSync(circleAsk::toggle)
        window.sendFast(ROUND_WRITTEN)
        assertFalse("circling turns off on lift", circleAsk.isActive)
        assertTrue("Undo window opens", circleAsk.isPending)
        assertNotNull("frozen Question captured", frozenQuestion)
        assertNotNull("frozen box captured", frozenBox)
        assertTrue(
            "circle writes no ink",
            open.pad
                .question(question)
                .strokes
                .isEmpty(),
        )

        write()
        waitUntil {
            open.pad
                .question(question)
                .strokes.size == 1
        }
        assertEquals(
            "next pen stroke writes",
            1,
            open.pad
                .question(question)
                .strokes.size,
        )
    }

    fun testFingerDragScrollsAndCirclingStaysOnQuestion() {
        open = openPad()
        question = open.pad.newQuestion()
        val deep = listOf(StrokePoint(10f, 1500f, 0.5f, 0))
        open.pad.add(question, Stroke(StrokeId("deep"), PageId.ofPdfPage(0), Tool.PEN, -1, 2f, 1L, deep))
        scrolls = QuestionScrolls()
        val ask = AskCircling<Question>(circleAsk)
        show { QuestionPage(open, ShownQuestion(question, gestures = gestures, ask = ask), scrolls, { penMode }) {} }
        val before = scrolls[question].topPt
        instrumentation.runOnMainSync(circleAsk::toggle)
        window.send(MotionEvent.ACTION_DOWN, finger(300f, 500f))
        window.send(MotionEvent.ACTION_MOVE, finger(300f, 300f))
        window.send(MotionEvent.ACTION_UP, finger(300f, 300f))
        var after = before
        instrumentation.runOnMainSync { after = scrolls[question].topPt }
        assertTrue("finger drag scrolled Question (was $before, now $after)", after > before)
        assertTrue("circling stays on", circleAsk.isActive)
    }

    fun testFingerTapTurnsCirclingOffOnQuestion() {
        open = openPad()
        question = open.pad.newQuestion()
        scrolls = QuestionScrolls()
        val ask = AskCircling<Question>(circleAsk)
        show {
            QuestionPage(open, ShownQuestion(question, gestures = gestures, ask = ask), scrolls, { penMode }) {}
        }
        instrumentation.runOnMainSync(circleAsk::toggle)
        val touch = finger(300f, 300f)
        window.send(MotionEvent.ACTION_DOWN, touch)
        window.send(MotionEvent.ACTION_UP, touch)
        assertFalse("finger tap turns circling off", circleAsk.isActive)
    }

    fun testUndoLeavesNoFile() {
        val pdf = documentFile()
        val queued = mutableListOf<() -> Unit>()
        val clock =
            object : Clock {
                override fun nowMs() = 1_000L

                override fun schedule(
                    delayMs: Long,
                    task: () -> Unit,
                ) = Scheduled {}.also { queued.add(task) }
            }
        open = OpenPad(pdf.toPath(), clock)
        question = open.pad.newQuestion()
        scrolls = QuestionScrolls()
        val ask =
            AskCircling<Question>(circleAsk) { frozen, box, liftedMs ->
                { open.pad.askQuestion(frozen, box, liftedMs) { sentCount++ } }
            }
        show { QuestionPage(open, ShownQuestion(question, gestures = gestures, ask = ask), scrolls, { penMode }) {} }
        instrumentation.runOnMainSync(circleAsk::toggle)
        window.sendFast(ROUND_WRITTEN)
        instrumentation.runOnMainSync {
            circleAsk.undo()
            circleAsk.settle()
        }
        queued.forEach { it() }
        assertEquals(0, sentCount)
        assertFalse(circleAsk.isPending)
        val padFolder = File("${pdf.path}.scratch")
        assertFalse("no pad folder created", padFolder.exists())
        assertFalse("no sent marker written", File(padFolder, "sent").exists())
    }

    fun testCutPicturePlacesSmallCircleOnWhiteStrip() {
        val bitmap = createBitmap(200, 400)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        canvas.drawRect(145f, 95f, 155f, 105f, Paint().apply { color = Color.BLACK })
        val png = bitmap.toPng()
        bitmap.recycle()

        val part = PagePart.of(PageRect(140f, 90f, 160f, 110f), 200f, 400f)
        val crop = cropBounds(200, 400, part)
        val out = cutPicture(png, part)
        val decoded = BitmapFactory.decodeByteArray(out, 0, out.size)
        try {
            assertEquals("strip keeps page width", 200, decoded.width)
            assertEquals("strip cuts vertical height", crop.bottom - crop.top, decoded.height)
            assertEquals("dot stays at its horizontal place", Color.BLACK, decoded.getPixel(150, 100 - crop.top))
            assertEquals("beside the circle is white", Color.WHITE, decoded.getPixel(20, 10))
        } finally {
            decoded.recycle()
        }
    }

    private fun newCircleAsk() = CircleAsk(log = {}, later = { _, _ -> Scheduled {} }, nowMs = { 1_000L })

    private fun finger(
        x: Float,
        y: Float,
    ) = Touch(0, MotionEvent.TOOL_TYPE_FINGER, x, y)
}
