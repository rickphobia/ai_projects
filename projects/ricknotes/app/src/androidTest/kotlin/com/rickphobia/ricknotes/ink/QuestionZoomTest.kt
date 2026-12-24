@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.Modifier
import com.rickphobia.ricknotes.viewer.QuestionPlace

/** The pen and fingers on a zoomed Question. CI doesn't run device tests, so run this on the emulator. */
internal class QuestionZoomTest : PenPageTest() {
    fun testInkStaysUnderThePenAtHalfSize() = inkStaysUnderThePen(HALF_SIZE)

    fun testInkStaysUnderThePenAtThreeTimesTheSize() = inkStaysUnderThePen(THREE_TIMES)

    fun testTheEraserTakesWhatItsCornerCrossesAtHalfSize() = eraserTakesWhatItCrosses(HALF_SIZE)

    fun testTheEraserTakesWhatItsCornerCrossesAtThreeTimesTheSize() = eraserTakesWhatItCrosses(THREE_TIMES)

    fun testTheLassoMovesAtHalfSize() = lassoMoves(HALF_SIZE)

    fun testTheLassoMovesAtThreeTimesTheSize() = lassoMoves(THREE_TIMES)

    fun testAPenBesideASmallPageLeavesNoInk() {
        for (mode in listOf(penMode, PenMode.Erase, PenMode.Lasso)) {
            penMode = mode
            at(HALF_SIZE) { kept ->
                line(from = 200f, to = 900f)
                assertNoInk(kept)
            }
        }
    }

    fun testWritingBelowASmallPageGrowsIt() {
        opensAt = HALF_SIZE
        val halfTheWindow: Around = { page ->
            Row {
                Box(Modifier.weight(1f)) { page() }
                Spacer(Modifier.weight(1f))
            }
        }
        onQuestionAt(widthShare = 0.5f, halfTheWindow) { kept ->
            val scale = pixelsPerPoint(HALF_SIZE) / 2
            val before = heightPt()
            assertTrue("the pen is below the page", 1200f / scale > before)
            line(from = 400f, to = 800f, y = 1200f)
            assertEquals(1200f, kept(1).single().top, TOLERANCE_PX)
            assertTrue("the page grew round the ink", heightPt() > 1200f / scale)
        }
    }

    fun testAPinchZoomsAndTheNextStrokeIsUnderThePen() =
        at(QuestionPlace()) { kept ->
            window.send(MotionEvent.ACTION_DOWN, finger(1, 1000f))
            window.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, 1), finger(1, 1000f), finger(2, 1400f))
            window.send(MotionEvent.ACTION_MOVE, finger(1, 800f), finger(2, 1600f))
            window.send(pointerAction(MotionEvent.ACTION_POINTER_UP, 1), finger(1, 800f), finger(2, 1600f))
            window.send(MotionEvent.ACTION_UP, finger(1, 800f))
            assertEquals(2f, place().zoom, 0.01f)
            line(FROM, TO)
            kept(1)
            assertUnderThePen(place())
        }

    fun testAPenThatLandsDuringAPinchWritesOneWholeStroke() =
        at(THREE_TIMES) { kept ->
            window.send(MotionEvent.ACTION_DOWN, finger(0, 1400f))
            window.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, 1), finger(0, 1400f), finger(2, 1800f))
            window.send(MotionEvent.ACTION_MOVE, finger(0, 1400f), finger(2, 2200f))
            val pinched = place()
            assertTrue("it zooms: $pinched", pinched.zoom > THREE_TIMES.zoom)
            val a = finger(0, 1400f)
            window.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, 2), a, finger(2, 2200f), pen(FROM, Y))
            window.send(MotionEvent.ACTION_MOVE, a, finger(2, 1900f), pen(900f, Y))
            window.send(MotionEvent.ACTION_MOVE, a, finger(2, 1600f), pen(1000f, Y))
            window.send(pointerAction(MotionEvent.ACTION_POINTER_UP, 2), a, finger(2, 1600f), pen(TO, Y))
            window.send(pointerAction(MotionEvent.ACTION_POINTER_UP, 1), a, finger(2, 1600f))
            window.send(MotionEvent.ACTION_UP, a)
            kept(1)
            assertEquals("the page stays under the pen", pinched, place())
            assertUnderThePen(pinched)
        }

    fun testAPinchWhileThePenWritesDoesNothing() =
        at(THREE_TIMES) { kept ->
            window.send(MotionEvent.ACTION_DOWN, pen(FROM, Y))
            val a = finger(0, 1400f)
            window.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, 1), pen(800f, Y), a)
            window.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, 2), pen(900f, Y), a, finger(2, 1800f))
            window.send(MotionEvent.ACTION_MOVE, pen(1000f, Y), a, finger(2, 2300f))
            window.send(pointerAction(MotionEvent.ACTION_POINTER_UP, 2), pen(1000f, Y), a, finger(2, 2300f))
            window.send(pointerAction(MotionEvent.ACTION_POINTER_UP, 1), pen(1000f, Y), a)
            window.send(MotionEvent.ACTION_UP, pen(TO, Y))
            kept(1)
            assertEquals(THREE_TIMES, place())
            assertUnderThePen(THREE_TIMES)
        }

    private fun inkStaysUnderThePen(place: QuestionPlace) =
        at(place) { kept ->
            line(FROM, TO)
            kept(1)
            assertUnderThePen(place)
            // As before with a palm down first.
            window.send(MotionEvent.ACTION_DOWN, PALM)
            window.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, 1), PALM, pen(FROM, Y))
            window.send(pointerAction(MotionEvent.ACTION_POINTER_UP, 0), PALM, pen(900f, Y))
            window.send(MotionEvent.ACTION_UP, pen(TO, Y))
            assertEquals(2, kept(2).size)
            assertUnderThePen(place)
        }

    private fun eraserTakesWhatItCrosses(place: QuestionPlace) =
        at(place) { kept ->
            line(FROM, TO)
            assertEquals(1, kept(1).size)
            penMode = PenMode.Erase
            // Round its end, then a V with only its corner across it.
            window.sendFast(
                listOf(pen(1050f, Y - 100f), pen(1250f, Y - 100f), pen(1250f, Y + 100f), pen(1050f, Y + 100f)),
            )
            assertEquals("gone round, not crossed", 1, kept(1).size)
            window.sendFast(listOf(pen(800f, Y - 100f), pen(850f, Y + 100f), pen(900f, Y - 100f)))
            assertNoInk(kept)
        }

    private fun lassoMoves(place: QuestionPlace) =
        at(place) { kept ->
            line(FROM, TO)
            val before = kept(1).single()
            penMode = PenMode.Lasso
            window.sendFast(
                listOf(pen(660f, Y - 50f), pen(1150f, Y - 50f), pen(1150f, Y + 50f), pen(660f, Y + 50f)),
            )
            window.sendFast(listOf(pen(900f, Y), pen(1200f, Y - 300f), pen(1000f, Y - 200f)))
            SystemClock.sleep(FRAME_MS * 10)
            val moved = kept(1).single()
            assertEquals("across", 100f, moved.left - before.left, TOLERANCE_PX)
            assertEquals("down", -200f, moved.top - before.top, TOLERANCE_PX)
        }

    private fun at(
        place: QuestionPlace,
        check: (KeptStrokes) -> Unit,
    ) {
        opensAt = place
        onQuestion(check)
    }

    private fun line(
        from: Float,
        to: Float,
        y: Float = Y,
    ) {
        window.send(MotionEvent.ACTION_DOWN, pen(from, y))
        window.send(MotionEvent.ACTION_MOVE, pen((from + to) / 2, y))
        window.send(MotionEvent.ACTION_UP, pen(to, y))
    }

    /** Every stroke kept goes from [FROM] to [TO] on the screen of a page at [place]. */
    private fun assertUnderThePen(place: QuestionPlace) {
        val scale = pixelsPerPoint(place)
        for (stroke in open.pad.question(question).strokes) {
            val span = Span.of(stroke, scale)
            assertEquals("across: $span", FROM + place.leftPt * scale, span.left, TOLERANCE_PX)
            assertEquals("its length: $span", TO - FROM, span.width, TOLERANCE_PX)
            assertEquals("down: $span", Y + place.topPt * scale, span.top, TOLERANCE_PX)
            assertEquals("straight: $span", 0f, span.height, TOLERANCE_PX)
        }
    }

    private fun pixelsPerPoint(place: QuestionPlace) = activity.window.decorView.width * place.zoom / PAGE_PT

    private fun place() = scrolls[question]

    private fun heightPt() = open.pad.question(question).heightPt

    private companion object {
        const val PAGE_PT = 595f
        const val Y = 700f

        // Both on the page at half size, which is the middle half of a landscape window.
        const val FROM = 700f
        const val TO = 1100f
        val HALF_SIZE = QuestionPlace(leftPt = -PAGE_PT / 2, zoom = 0.5f)
        val THREE_TIMES = QuestionPlace(topPt = 120f, leftPt = 60f, zoom = 3f)

        fun finger(
            id: Int,
            x: Float,
        ) = Touch(id, MotionEvent.TOOL_TYPE_FINGER, x, 400f)
    }
}
