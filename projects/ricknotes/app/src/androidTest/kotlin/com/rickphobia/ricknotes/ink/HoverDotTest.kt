@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.touch.FingerGestures
import com.rickphobia.ricknotes.viewer.QuestionPlace
import com.rickphobia.ricknotes.viewer.questionPicture

/** The dot under a hovering pen. CI doesn't run device tests, so run this on the emulator. */
internal class HoverDotTest : PenPageTest() {
    private var on by mutableStateOf(true)

    private val withSetting: Around = { page -> CompositionLocalProvider(LocalHoverDot provides on) { page() } }

    fun testItFollowsThePenOverADocumentUntilItLeaves() =
        onDocument {
            assertNoDot()
            hover(500f, 700f, MotionEvent.ACTION_HOVER_ENTER)
            assertDotAt(500f, 700f)
            hover(900f, 400f)
            assertDotAt(900f, 400f)
            hover(900f, 400f, MotionEvent.ACTION_HOVER_EXIT)
            assertNoDot()
        }

    fun testItFollowsThePenOverAQuestionAtEveryZoom() {
        for (place in listOf(QuestionPlace(), HALF_SIZE, THREE_TIMES)) {
            opensAt = place
            onQuestion {
                hover(900f, 700f)
                assertDotAt(900f, 700f)
                window.send(MotionEvent.ACTION_HOVER_EXIT, pen(900f, 700f))
                assertNoDot()
            }
        }
    }

    fun testItGoesWhenThePenLands() {
        val lands = {
            hover(900f, 700f)
            assertDotAt(900f, 700f)
            window.send(MotionEvent.ACTION_DOWN, pen(900f, 700f))
            assertNoDot()
            window.send(MotionEvent.ACTION_MOVE, pen(950f, 700f))
            assertNoDot()
            window.send(MotionEvent.ACTION_UP, pen(1000f, 700f))
            assertNoDot()
        }
        onDocument { lands() }
        onQuestion { lands() }
    }

    fun testItGoesWhenTheToolChanges() {
        val changes = {
            hover(900f, 700f)
            assertDotAt(900f, 700f)
            val pen = penMode
            penMode = PenMode.Erase
            SystemClock.sleep(SETTLE_MS)
            assertNoDot()
            hover(910f, 700f)
            assertDotAt(910f, 700f)
            penMode = PenMode.Lasso
            SystemClock.sleep(SETTLE_MS)
            hover(920f, 700f)
            assertNoDot()
            penMode = pen
            SystemClock.sleep(SETTLE_MS)
        }
        onDocument { changes() }
        onQuestion { changes() }
    }

    fun testTheSettingTurnsItOffAlsoWhileItShows() {
        val turnsOff = {
            on = true
            SystemClock.sleep(SETTLE_MS)
            hover(900f, 700f)
            assertDotAt(900f, 700f)
            on = false
            SystemClock.sleep(SETTLE_MS)
            assertNoDot()
            hover(910f, 700f)
            assertNoDot()
        }
        onDocumentAt(FULL_SIZE, withSetting) { turnsOff() }
        on = true
        onQuestionAt(widthShare = 1f, withSetting) { turnsOff() }
    }

    fun testItGoesBesideThePage() {
        onDocumentAt(pageAt(left = 0f, top = 300f, pixelsPerPoint = 1f), { it() }) {
            hover(900f, 700f)
            assertDotAt(900f, 700f)
            hover(900f, 200f)
            assertNoDot()
        }
        opensAt = HALF_SIZE
        onQuestion {
            hover(900f, 700f)
            assertDotAt(900f, 700f)
            hover(200f, 700f)
            assertNoDot()
        }
    }

    fun testUnderAStillPenItFollowsTheZoom() {
        penMode = PenMode.Erase
        var page by mutableStateOf(FULL_SIZE)
        ink = DocumentInk.open(documentFile(), pageCount = 1)
        show { InkLayer(ink, { listOf(page) }, scrolled, { penMode }, FingerGestures()) }
        hover(900f, 700f)
        val before = dot().width
        page = pageAt(0f, 0f, pixelsPerPoint = 3f)
        SystemClock.sleep(SETTLE_MS)
        assertDotAt(900f, 700f)
        assertTrue("it grew from $before to ${dot().width}", dot().width > before * 2)
        page = pageAt(0f, 1000f, pixelsPerPoint = 3f)
        SystemClock.sleep(SETTLE_MS)
        assertNoDot()
        instrumentation.runOnMainSync(ink::close)
    }

    fun testItGoesWithThePenToTheOtherPane() {
        val beside: Around = { page ->
            Row {
                Box(Modifier.weight(1f)) { page() }
                Box(Modifier.weight(1f)) { page() }
            }
        }
        onDocumentAt(FULL_SIZE, beside) {
            val half = activity.window.decorView.width / 2f
            hover(half - 100f, 700f, MotionEvent.ACTION_HOVER_ENTER)
            assertEquals(listOf(true, false), dots().map { it.isShowing })
            // After a jump Compose sends one of the two pages nothing more until a touch ends.
            repeat(2) {
                for (x in listOf(half + 100f, half + 150f)) {
                    hover(x, 700f)
                    assertEquals(listOf(false, true), dots().map { it.isShowing })
                }
                for (x in listOf(half - 100f, half - 150f)) {
                    hover(x, 700f)
                    assertEquals(listOf(true, false), dots().map { it.isShowing })
                }
            }
        }
    }

    fun testItGoesWhenTheWindowLosesItsFocus() =
        onDocument {
            hover(900f, 700f)
            assertDotAt(900f, 700f)
            instrumentation.runOnMainSync {
                android.app
                    .AlertDialog
                    .Builder(activity)
                    .setMessage("A dialog")
                    .show()
            }
            SystemClock.sleep(SETTLE_MS)
            assertNoDot()
        }

    fun testAReadOnlyDocumentHasNone() {
        val pdf = documentFile()
        java.io.File(pdf.path + ".ink.json").writeText("not ink")
        ink = DocumentInk.open(pdf, pageCount = 1)
        assertTrue(ink.readOnly)
        show { InkLayer(ink, { listOf(FULL_SIZE) }, scrolled, { penMode }, FingerGestures()) }
        hover(900f, 700f)
        assertNoDot()
        instrumentation.runOnMainSync(ink::close)
    }

    fun testASendIsTheSameWithItShowing() =
        onQuestion { kept ->
            write()
            kept(1)
            val before = checkNotNull(questionPicture(open.pad.question(question), head = null))
            hover(900f, 700f)
            assertDotAt(900f, 700f)
            val after = checkNotNull(questionPicture(open.pad.question(question), head = null))
            assertTrue(before.contentEquals(after))
            assertEquals("a hover leaves no ink", 1, kept(1).size)
        }

    fun testFollowingThePenDrawsNothingAgain() {
        lateinit var page: CountingPage
        show { AndroidView({ CountingPage(it).also { made -> page = made } }, Modifier.fillMaxSize()) }
        onMain {
            page.dot.show(PenMode.Draw(InkTool.Highlighter), on = true)
            page.dot.follow(hovering(100f))
        }
        SystemClock.sleep(SETTLE_MS)
        val drawn = page.drawn
        assertTrue("the page was drawn", drawn > 0)
        repeat(HOVERS) { step ->
            onMain { page.dot.follow(hovering(100f + step * 10)) }
            SystemClock.sleep(FRAME_MS)
        }
        assertTrue(page.dot.isShowing)
        // Leaving and coming back too.
        onMain { page.dot.hide() }
        SystemClock.sleep(SETTLE_MS)
        onMain { page.dot.follow(hovering(100f)) }
        SystemClock.sleep(SETTLE_MS)
        assertEquals("times the page was drawn", drawn, page.drawn)
    }

    /** A page that counts how often it is drawn. */
    private class CountingPage(
        context: Context,
    ) : FrameLayout(context) {
        val dot = HoverDot(context) { FULL_SIZE }
        var drawn = 0

        init {
            setWillNotDraw(false)
            addView(dot)
        }

        override fun onDraw(canvas: Canvas) {
            drawn++
        }
    }

    private fun hovering(x: Float) = ScreenPoint(x, 700f)

    private fun onMain(run: () -> Unit) = instrumentation.runOnMainSync(run)

    private fun hover(
        x: Float,
        y: Float,
        action: Int = MotionEvent.ACTION_HOVER_MOVE,
    ) = window.send(action, pen(x, y))

    private fun dots(): List<HoverDot> {
        fun View.found(): List<HoverDot> =
            when (this) {
                is HoverDot -> listOf(this)
                is ViewGroup -> List(childCount, ::getChildAt).flatMap { it.found() }
                else -> emptyList()
            }
        var found = emptyList<HoverDot>()
        onMain { found = activity.window.decorView.found() }
        return found
    }

    private fun dot() = dots().single()

    private fun assertNoDot() = assertFalse("no dot", dot().isShowing)

    /** The dot shows with its middle at ([x], [y]) of the window. */
    private fun assertDotAt(
        x: Float,
        y: Float,
    ) {
        val dot = dot()
        assertTrue("a dot shows", dot.isShowing)
        val corner = IntArray(2).also(dot::getLocationInWindow)
        assertEquals("across", x, corner[0] + dot.width / 2f, 1f)
        assertEquals("down", y, corner[1] + dot.height / 2f, 1f)
    }

    private companion object {
        const val SETTLE_MS = 300L
        const val HOVERS = 30
        val HALF_SIZE = QuestionPlace(leftPt = -595f / 2, zoom = 0.5f)
        val THREE_TIMES = QuestionPlace(topPt = 120f, leftPt = 60f, zoom = 3f)
    }
}
