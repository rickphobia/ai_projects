@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.MainActivity
import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.scratch.AskedLink
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.core.touch.FingerGestures
import com.rickphobia.ricknotes.core.touch.TouchAction
import com.rickphobia.ricknotes.viewer.AskedHead
import com.rickphobia.ricknotes.viewer.OpenPad
import com.rickphobia.ricknotes.viewer.QuestionPage
import com.rickphobia.ricknotes.viewer.QuestionPlace
import com.rickphobia.ricknotes.viewer.QuestionScrolls
import com.rickphobia.ricknotes.viewer.ShownQuestion
import java.io.File
import java.nio.file.Files

/** The strokes a page has kept, once it has as many as given or time is up. */
internal typealias KeptStrokes = (Int) -> List<Span>

/** What is shown round the page the pen writes on. */
internal typealias Around = @Composable (@Composable () -> Unit) -> Unit

/**
 * Shows each page the pen writes on in a real Compose window, sends it touches through [window] and
 * reads back the strokes it kept.
 */
internal abstract class PenPageTest : InstrumentationTestCase() {
    lateinit var activity: MainActivity
    lateinit var ink: DocumentInk
    lateinit var window: WindowTouches
    var penMode: PenMode by mutableStateOf(PenMode.Draw(InkTool.Pen(PenColour.BLACK)))
    var gestures = FingerGestures()

    /** The Question [onQuestion] shows, in the scratch pad it is in. */
    lateinit var open: OpenPad
    var question = 0
    lateinit var scrolls: QuestionScrolls
    var opensAt = QuestionPlace()

    /** The asked question it answers, if any, and what shows of it. */
    var asked: AskedLink? = null
    var askedHead: AskedHead? = null
    val scrolled = Scrolled()
    private lateinit var folder: File

    override fun setUp() {
        val context = instrumentation.targetContext
        folder = Files.createTempDirectory(context.cacheDir.toPath(), "pen").toFile()
        activity = launchActivity(context.packageName, MainActivity::class.java, null)
        window = WindowTouches(instrumentation, activity)
    }

    override fun tearDown() {
        activity.finish()
        folder.deleteRecursively()
        super.tearDown()
    }

    fun onDocument(check: (KeptStrokes) -> Unit) = onDocumentAt(FULL_SIZE, { it() }, check)

    /** A Document with its one page at [page], and its ink layer wherever [around] puts it. */
    fun onDocumentAt(
        page: PagePlacement,
        around: Around,
        check: (KeptStrokes) -> Unit,
    ) {
        val pdf = documentFile()
        ink = DocumentInk.open(pdf, pageCount = 1)
        show { around { InkLayer(ink, { listOf(page) }, scrolled, InkInput({ penMode }, gestures)) } }
        check { count -> settled(count) { ink.snapshot().strokes.map { Span.of(it, page.pixelsPerPoint) } } }
        instrumentation.runOnMainSync(ink::close)
        // The folder is deleted next, and a save still to come would fail and retry.
        waitUntil { !InkSessions.isOpen(pdf) }
    }

    fun onRedoPad(check: (KeptStrokes) -> Unit) = onRedoPadAt({ it() }, check)

    fun onRedoPadAt(
        around: Around,
        check: (KeptStrokes) -> Unit,
    ) {
        val strokes = mutableStateListOf<DrawnStroke>()
        show { around { RedoPad(strokes) } }
        check { count ->
            settled(count) { strokes.map { Span.of(it.stroke, activity.resources.displayMetrics.density) } }
        }
    }

    fun onQuestion(check: (KeptStrokes) -> Unit) = onQuestionAt(widthShare = 1f, { it() }, check)

    /** A Question where [around] puts it, [widthShare] of the window wide, at [opensAt]. */
    fun onQuestionAt(
        widthShare: Float,
        around: Around,
        check: (KeptStrokes) -> Unit,
    ) {
        open = openPad()
        question = asked?.let(open.pad::ask) ?: open.pad.newQuestion()
        val shown = ShownQuestion(question, askedHead, gestures = gestures)
        scrolls = QuestionScrolls().apply { this[question] = opensAt }
        show { around { QuestionPage(open, shown, scrolls, { penMode }, switch = {}) } }
        val pixelsPerPoint = activity.window.decorView.width * widthShare * opensAt.zoom / Paper.WIDTH_PT
        check { count ->
            settled(count) {
                open.pad
                    .question(question)
                    .strokes
                    .map { Span.of(it, pixelsPerPoint) }
            }
        }
    }

    fun openPad() = OpenPad(documentFile().toPath(), NeverSaves)

    fun documentFile() = File(folder, "Week 3.pdf").apply { writeText("a Document") }

    fun show(content: @Composable () -> Unit) {
        instrumentation.runOnMainSync { activity.setContent { content() } }
        SystemClock.sleep(SETTLE_MS)
    }

    // Read out first: a check that fails on the main thread takes the app down with it.
    fun lassoSelects(): Boolean {
        var selects = false
        instrumentation.runOnMainSync { selects = ink.lasso.selection != null }
        return selects
    }

    fun write() {
        window.send(MotionEvent.ACTION_DOWN, pen(500f, y = WRITTEN_Y))
        window.send(MotionEvent.ACTION_MOVE, pen(700f, y = WRITTEN_Y))
        window.send(MotionEvent.ACTION_UP, pen(900f, y = WRITTEN_Y))
    }

    /** Drags the pen down from the middle of the stroke [write] left: that moves it only if the Lasso holds it. */
    fun lassoMovesTheStroke(kept: KeptStrokes): Boolean {
        val before = kept(1).single().top
        window.send(MotionEvent.ACTION_DOWN, pen(700f, WRITTEN_Y))
        window.send(MotionEvent.ACTION_MOVE, pen(700f, WRITTEN_Y + DRAG_PX))
        window.send(MotionEvent.ACTION_UP, pen(700f, WRITTEN_Y + DRAG_PX))
        val moved = kept(1).single().top - before
        assertEquals("all the way or not at all", if (moved > DRAG_PX / 2) DRAG_PX else 0f, moved, TOLERANCE_PX)
        return moved > DRAG_PX / 2
    }

    fun assertWholeStrokes(
        count: Int,
        spans: List<Span>,
    ) {
        assertEquals("strokes: $spans", count, spans.size)
        for (span in spans) {
            assertEquals("the whole stroke is kept: $span", 400f, span.width, TOLERANCE_PX)
            assertEquals("nothing is joined on to it: $span", 0f, span.height, TOLERANCE_PX)
        }
    }

    fun assertNoInk(kept: KeptStrokes) = assertEquals("no ink", emptyList<Span>(), kept(0))

    /** The strokes once Jetpack Ink, which hands each back some frames later, has given [count] or time is up. */
    private fun settled(
        count: Int,
        read: () -> List<Span>,
    ): List<Span> {
        fun now(): List<Span> {
            var spans = emptyList<Span>()
            instrumentation.runOnMainSync { spans = read() }
            return spans
        }
        waitUntil { now().size >= count }
        // One stroke too many may still be on its way.
        SystemClock.sleep(SETTLE_MS)
        return now()
    }

    fun waitUntil(done: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + WAIT_MS
        while (!done() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(FRAME_MS)
    }

    // The folder is deleted at the end, so a save must not still be waiting.
    private object NeverSaves : Clock {
        override fun nowMs() = System.currentTimeMillis()

        override fun schedule(
            delayMs: Long,
            task: () -> Unit,
        ) = Scheduled {}
    }

    companion object {
        const val WRITTEN_Y = 900f
        const val TOLERANCE_PX = 3f
        private const val DRAG_PX = 100f
        private const val PAGE_PT = 4000f
        private const val SETTLE_MS = 500L
        private const val WAIT_MS = 5_000L

        /** Goes across the stroke [write] leaves, for the Eraser. */
        val ACROSS_WRITTEN = listOf(pen(600f, WRITTEN_Y - 50f), pen(600f, WRITTEN_Y + 50f))

        /** Goes across it and back: its corner is over the stroke's other side, its ends are not. */
        val CORNER_ACROSS_WRITTEN =
            listOf(pen(600f, WRITTEN_Y - 100f), pen(650f, WRITTEN_Y + 100f), pen(700f, WRITTEN_Y - 100f))

        /** Goes round the stroke [write] leaves, for the Lasso. */
        val ROUND_WRITTEN =
            listOf(
                pen(450f, WRITTEN_Y - 50f),
                pen(950f, WRITTEN_Y - 50f),
                pen(950f, WRITTEN_Y + 50f),
                pen(450f, WRITTEN_Y + 50f),
            )

        fun pageAt(
            left: Float,
            top: Float,
            pixelsPerPoint: Float,
        ) = PagePlacement(PageId.ofPdfPage(0), left, top, pixelsPerPoint, PAGE_PT, PAGE_PT)

        val FULL_SIZE = pageAt(0f, 0f, 1f)
    }
}

/** Where a stroke is on its page and how far it reaches across and down, in pixels. */
internal data class Span(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    companion object {
        fun of(
            stroke: Stroke,
            pixelsPerPoint: Float,
        ): Span {
            val xs = stroke.points.map { it.x * pixelsPerPoint }
            val ys = stroke.points.map { it.y * pixelsPerPoint }
            return Span(xs.min(), ys.min(), xs.max() - xs.min(), ys.max() - ys.min())
        }
    }
}

/** The fingers' scrolling of a page, which stays where it is. */
internal class Scrolled : TouchNavigation {
    var byPx = 0f
        private set
    var ends = 0
        private set

    override fun stop() = Unit

    override fun scroll(action: TouchAction.Scroll) {
        byPx += action.dy
    }

    override fun pinch(action: TouchAction.Pinch) = Unit

    override fun scrollEnd() {
        ends++
    }
}
