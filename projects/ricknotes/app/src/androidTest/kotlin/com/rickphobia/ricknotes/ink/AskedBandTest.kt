@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.scratch.Asked
import com.rickphobia.ricknotes.core.scratch.AskedLink
import com.rickphobia.ricknotes.core.scratch.AskedQuestions
import com.rickphobia.ricknotes.viewer.AskedHead
import com.rickphobia.ricknotes.viewer.QuestionPlace
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files

/** A real window with an asked question at the top of the page: what shows, and where the pen's ink goes. */
internal class AskedBandTest : PenPageTest() {
    private val scale get() = activity.window.decorView.width / PAGE_PT

    fun testWithLongWorkingTheQuestionStaysAndInkIsUnderThePen() =
        answering(LINES_SHORT, scrolledPt = 300f) { kept ->
            val headPx = checkNotNull(asked).headPt * scale
            assertTrue("the question is on the screen", hasInk(0f, headPx - 8))
            write()
            val headPt = checkNotNull(asked).headPt
            assertEquals(WRITTEN_Y - headPx + (headPt + 300f) * scale, kept(1).single().top, TOLERANCE_PX)
            assertTrue("it shows where it was written", hasInk(WRITTEN_Y - 4, WRITTEN_Y + 4))
        }

    fun testALongQuestionScrollsUnderAFingerAndTheWorkingStays() =
        answering(LINES_LONG, scrolledPt = 0f) {
            val before = picture()
            val from = 400f
            window.send(MotionEvent.ACTION_DOWN, finger(from))
            for (y in listOf(300f, 200f, 100f)) window.send(MotionEvent.ACTION_MOVE, finger(y))
            window.send(MotionEvent.ACTION_UP, finger(100f))
            SystemClock.sleep(200)
            assertTrue("the question moved", scrolls.asked[question].topPt > 0)
            assertEquals("the working didn't", QuestionPlace(topPt = checkNotNull(asked).headPt), scrolls[question])
            assertFalse("other words show", before.sameAs(picture()))
        }

    fun testInkOverTheQuestionStaysThereWhileTheWorkingScrolls() =
        answering(LINES_LONG, scrolledPt = 0f) { kept ->
            penMode = RED
            line(ON_QUESTION_Y, ON_QUESTION_Y)
            assertEquals("its place on the page", ON_QUESTION_Y, kept(1).single().top, TOLERANCE_PX)
            instrumentation.runOnMainSync {
                scrolls[question] =
                    QuestionPlace(
                        topPt = checkNotNull(asked).headPt + 200,
                    )
            }
            line(WRITTEN_Y, WRITTEN_Y)
            kept(2)
            val shown = picture()
            for (y in listOf(ON_QUESTION_Y, WRITTEN_Y)) assertTrue("ink at $y", shown.isRed(AT_X, y))
        }

    fun testTheEraserTakesOnlyWhatShowsUnderIt() =
        answering(LINES_LONG, scrolledPt = 0f) { kept ->
            val edge = activity.window.decorView.height * SHARE
            // Just below the question, then scrolled up out of sight.
            line(edge + 60, edge + 60)
            assertEquals(1, kept(1).size)
            instrumentation.runOnMainSync {
                scrolls[question] = QuestionPlace(topPt = checkNotNull(asked).headPt + 200f / scale)
            }
            penMode = PenMode.Erase
            // From the working up over the question, through where the hidden line would be.
            window.sendFast(listOf(pen(AT_X, edge + 100), pen(AT_X, edge - 60), pen(AT_X, edge - 300)))
            assertEquals("the hidden ink stays", 1, kept(1).size)
        }

    fun testAStrokePastTheLineKeepsOnlyWhatShowed() =
        answering(LINES_LONG, scrolledPt = 20f) { kept ->
            val edge = activity.window.decorView.height * SHARE
            line(edge + 200, edge - 200)
            val stroke = kept(1).single()
            val topPt = stroke.top / scale
            assertTrue("it ends at the line: $topPt", topPt >= checkNotNull(asked).headPt + 20f - 1)
            assertTrue("and gets there: $stroke", stroke.height > 0)
        }

    fun testTheEraserAtTheLineLeavesHiddenInkJustPastIt() =
        answering(LINES_LONG, scrolledPt = 0f) { kept ->
            val edge = activity.window.decorView.height * SHARE
            line(edge + 2 * scale, edge + 2 * scale)
            assertEquals(1, kept(1).size)
            val headPt = checkNotNull(asked).headPt
            instrumentation.runOnMainSync {
                scrolls[question] = QuestionPlace(topPt = headPt + 100)
                // Its end shows, so the hidden line is right below it on the page.
                scrolls.asked[question] = QuestionPlace(topPt = headPt)
            }
            penMode = PenMode.Erase
            window.sendFast(listOf(pen(550f, edge - 2), pen(AT_X, edge - 2), pen(850f, edge - 2)))
            assertEquals("the hidden ink stays", 1, kept(1).size)
        }

    private fun answering(
        lines: Int,
        scrolledPt: Float,
        check: (KeptStrokes) -> Unit,
    ) {
        val head = runBlocking { AskedHead.load(words(lines), "can't be shown") }
        askedHead = head
        asked = AskedLink(1000, head.heightPt)
        opensAt = QuestionPlace(topPt = head.heightPt + scrolledPt)
        onQuestion(check)
    }

    private fun words(lines: Int): Asked {
        val folder = Files.createTempDirectory(instrumentation.targetContext.cacheDir.toPath(), "asked").toFile()
        try {
            val files = File(folder, "Week 3.pdf.scratch/asked").apply { mkdirs() }
            File(files, "1000.md").writeText(List(lines) { "Line $it: find the current in R$it." }.joinToString("\n"))
            return AskedQuestions(File(folder, "Week 3.pdf").toPath()).look().single()
        } finally {
            folder.deleteRecursively()
        }
    }

    private fun line(
        from: Float,
        to: Float,
    ) {
        window.send(MotionEvent.ACTION_DOWN, pen(500f, from))
        window.send(MotionEvent.ACTION_MOVE, pen(700f, (from + to) / 2))
        window.send(MotionEvent.ACTION_UP, pen(900f, to))
    }

    private fun picture(): Bitmap {
        SystemClock.sleep(300)
        return checkNotNull(instrumentation.uiAutomation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)
    }

    /** Dark pixels between two heights of the window, left of the middle. */
    private fun hasInk(
        from: Float,
        to: Float,
    ): Boolean {
        val shown = picture()
        return (from.toInt() until to.toInt()).any { y -> (0 until shown.width / 2).any { shown.isDark(it, y) } }
    }

    private fun Bitmap.isDark(
        x: Int,
        y: Int,
    ) = getPixel(x, y).let { Color.red(it) < 90 && Color.green(it) < 90 && Color.blue(it) < 90 }

    private fun Bitmap.isRed(
        x: Float,
        y: Float,
    ) = getPixel(x.toInt(), y.toInt()).let { Color.red(it) > 150 && Color.green(it) < 100 && Color.blue(it) < 100 }

    private companion object {
        const val PAGE_PT = 595f
        const val LINES_SHORT = 2
        const val LINES_LONG = 60
        const val SHARE = 0.4f
        const val ON_QUESTION_Y = 300f
        const val AT_X = 650f
        val RED = PenMode.Draw(InkTool.Pen(PenColour.RED))

        fun finger(y: Float) = Touch(0, MotionEvent.TOOL_TYPE_FINGER, 1500f, y)
    }
}
