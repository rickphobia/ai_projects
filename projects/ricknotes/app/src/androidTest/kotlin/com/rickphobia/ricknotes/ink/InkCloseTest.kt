@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.ink.authoring.InProgressStrokesView
import com.rickphobia.ricknotes.core.touch.FingerGestures
import com.rickphobia.ricknotes.viewer.QuestionPage
import com.rickphobia.ricknotes.viewer.QuestionScrolls
import com.rickphobia.ricknotes.viewer.ShownQuestion
import java.lang.ref.WeakReference
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A page that goes away while Jetpack Ink draws on it closes only between two draws, and leaves neither itself nor
 * its thread in memory (decision 0014).
 * CI runs this only at night, so run this on the emulator with every Jetpack Ink update.
 */
internal class InkCloseTest : PenPageTest() {
    fun testDocumentClosesAfterTheDraw() {
        ink = DocumentInk.open(documentFile(), pageCount = 1)
        closesAfterTheDraw { DocumentPage() }
        instrumentation.runOnMainSync(ink::close)
    }

    fun testRedoClosesAfterTheDraw() = closesAfterTheDraw { RedoPad(remember { mutableStateListOf() }) }

    fun testQuestionClosesAfterTheDraw() {
        val open = openPad()
        val number = open.pad.newQuestion()
        val shown = ShownQuestion(number)
        closesAfterTheDraw { QuestionPage(open, shown, QuestionScrolls(), { penMode }, switch = {}) }
    }

    fun testBothPanesOpenedTogetherCloseAfterTheirOwnDraw() =
        closesAfterTheDraw(pages = 2) {
            Row {
                repeat(2) { Box(Modifier.weight(1f).fillMaxHeight()) { RedoPad(remember { mutableStateListOf() }) } }
            }
        }

    fun testTheAppSurvivesDocumentsClosedWhileWriting() {
        ink = DocumentInk.open(documentFile(), pageCount = 1)
        survivesClosingWhileWriting { DocumentPage() }
        instrumentation.runOnMainSync(ink::close)
    }

    fun testTheAppSurvivesQuestionsClosedWhileWriting() {
        val open = openPad()
        val number = open.pad.newQuestion()
        val shown = ShownQuestion(number)
        survivesClosingWhileWriting { QuestionPage(open, shown, QuestionScrolls(), { penMode }, switch = {}) }
    }

    fun testDocumentsClosedWhileOpeningLeaveMemory() {
        ink = DocumentInk.open(documentFile(), pageCount = 1)
        leavesMemory { DocumentPage() }
        instrumentation.runOnMainSync(ink::close)
    }

    fun testQuestionsClosedWhileOpeningLeaveMemory() {
        val open = openPad()
        val number = open.pad.newQuestion()
        val shown = ShownQuestion(number)
        leavesMemory { QuestionPage(open, shown, QuestionScrolls(), { penMode }, switch = {}) }
    }

    @Composable
    private fun DocumentPage() = InkLayer(ink, { listOf(FULL_SIZE) }, scrolled, InkInput({ penMode }, FingerGestures()))

    /** With each of the [pages] that [content] shows busy in turn: a task on its Ink thread stands in for a slow draw. */
    private fun closesAfterTheDraw(
        pages: Int = 1,
        content: @Composable () -> Unit,
    ) {
        repeat(pages) { busy ->
            val before = inkThreads()
            show(content)
            val opened = inkThreads() - before
            assertEquals("each page has an Ink thread of its own", pages, opened.size)
            val inkThread = Handler(opened.elementAt(busy).looper)
            val drawing = CountDownLatch(1)
            val drawn = CountDownLatch(1)
            inkThread.post {
                drawing.countDown()
                SystemClock.sleep(DRAW_MS)
                drawn.countDown()
            }
            assertTrue("the draw began", drawing.await(1, TimeUnit.SECONDS))
            assertTrue("page $busy closed in the middle of the draw", drawnOnceClosed(drawn))
            for (thread in opened) {
                val goesOn = CountDownLatch(1)
                Handler(thread.looper).post(goesOn::countDown)
                assertTrue("Ink's thread goes on after the close", goesOn.await(1, TimeUnit.SECONDS))
            }
        }
    }

    // Read out on the main thread, the moment the page is gone.
    private fun drawnOnceClosed(drawn: CountDownLatch): Boolean {
        var done = false
        instrumentation.runOnMainSync {
            close()
            done = drawn.count == 0L
        }
        return done
    }

    private fun survivesClosingWhileWriting(content: @Composable () -> Unit) =
        repeat(CLOSES) {
            show(content)
            window.send(MotionEvent.ACTION_DOWN, pen(500f))
            repeat(MOVES) { window.send(MotionEvent.ACTION_MOVE, pen(520f + it * 20f)) }
            instrumentation.runOnMainSync(::close)
        }

    /** Closes pages at every stage of opening, then counts the pages, Ink's buffers and its threads that are left. */
    private fun leavesMemory(content: @Composable () -> Unit) {
        val threadsBefore = inkThreads().size
        val closed =
            (0 until CLOSES).map { round ->
                instrumentation.runOnMainSync { activity.setContent { content() } }
                val inkView = shownInkView()
                val both = WeakReference(inkView.parent as View) to WeakReference(inkView)
                SystemClock.sleep(round * OPENING_STEP_MS)
                instrumentation.runOnMainSync(::close)
                both
            }
        // What Ink had begun to open is done by then.
        SystemClock.sleep(OPENED_MS)
        repeat(COLLECTIONS) {
            Runtime.getRuntime().gc()
            Runtime.getRuntime().runFinalization()
            SystemClock.sleep(COLLECTION_MS)
        }
        // The next page ends the threads of those collected.
        show(content)
        instrumentation.runOnMainSync(::close)
        SystemClock.sleep(THREADS_ENDED_MS)

        val held = closed.count { (page, _) -> page.get() != null }
        assertTrue("$held of $CLOSES closed pages are still in memory", held <= FEW)
        // A buffer Ink forgot to close keeps its ink view for good.
        val open = closed.count { (_, inkView) -> inkView.get() != null }
        assertTrue("$open of $CLOSES closed pages left a buffer open", open <= FEW)
        val threads = inkThreads().size - threadsBefore
        assertTrue("$threads Ink threads are left of $CLOSES closed pages", threads <= FEW)
    }

    private fun shownInkView(): View {
        val deadline = SystemClock.uptimeMillis() + SHOWN_MS
        while (true) {
            var found: View? = null
            instrumentation.runOnMainSync { found = inkView(activity.window.decorView) }
            found?.let { return it }
            assertTrue("the page is shown", SystemClock.uptimeMillis() < deadline)
        }
    }

    private fun inkView(view: View): View? =
        when (view) {
            is InProgressStrokesView -> view
            is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { inkView(view.getChildAt(it)) }
            else -> null
        }

    // Takes the page out of the window at once, where Compose would wait for the next frame.
    private fun close() = activity.setContentView(View(activity))

    private fun inkThreads(): Set<HandlerThread> =
        Thread
            .getAllStackTraces()
            .keys
            .filterIsInstance<HandlerThread>()
            .filterTo(mutableSetOf()) { it.name.endsWith("_Render") }

    private companion object {
        const val DRAW_MS = 300L
        const val CLOSES = 20
        const val MOVES = 10
        const val OPENING_STEP_MS = 25L
        const val OPENED_MS = 1_500L
        const val SHOWN_MS = 5_000L
        const val COLLECTIONS = 3
        const val COLLECTION_MS = 300L

        // They end 5 s after their page is found collected.
        const val THREADS_ENDED_MS = 5_500L

        // The page showing last may still be held by the window, and its thread runs until the page after it.
        const val FEW = 3
    }
}
