@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.os.SystemClock
import android.view.MotionEvent
import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.ink.Stroke

/**
 * A one-finger tap outside a Lasso selection lets go on a page and on a Question; a tap inside,
 * a scroll, a pinch, a palm and a finger tap beside a resting palm do not.
 */
internal class LassoFingerTapTest : PenPageTest() {
    fun testOneFingerTapOutsideLetsGoOnPage() =
        selectedOnPage { kept ->
            tap(OUTSIDE_X, OUTSIDE_Y)
            assertFalse("still selected", lassoSelects())
            assertFalse("still moves", lassoMovesTheStroke(kept))
        }

    fun testOneFingerTapInsideKeepsSelectionOnPage() =
        selectedOnPage { kept ->
            tap(700f, WRITTEN_Y)
            assertTrue("cleared by inside tap", lassoSelects())
            assertTrue("no longer moves", lassoMovesTheStroke(kept))
        }

    fun testScrollKeepsSelectionOnPage() =
        selectedOnPage { kept ->
            scroll()
            assertTrue("cleared by scroll", lassoSelects())
            assertTrue("no longer moves", lassoMovesTheStroke(kept))
        }

    fun testPinchKeepsSelectionOnPage() =
        selectedOnPage { kept ->
            pinch()
            assertTrue("cleared by pinch", lassoSelects())
            assertTrue("no longer moves", lassoMovesTheStroke(kept))
        }

    fun testPalmKeepsSelectionOnPage() =
        selectedOnPage { kept ->
            palmTap()
            assertTrue("cleared by palm", lassoSelects())
            assertTrue("no longer moves", lassoMovesTheStroke(kept))
        }

    fun testFingerTapBesideRestingPalmKeepsSelectionOnPage() =
        selectedOnPage { kept ->
            fingerTapBesidePalm()
            assertTrue("cleared by tap beside palm", lassoSelects())
            assertTrue("no longer moves", lassoMovesTheStroke(kept))
        }

    fun testOneFingerTapOutsideLetsGoOnQuestion() =
        selectedOnQuestion { kept ->
            tap(OUTSIDE_X, OUTSIDE_Y)
            assertFalse("still moves", lassoMovesTheStroke(kept))
        }

    fun testOneFingerTapInsideKeepsSelectionOnQuestion() =
        selectedOnQuestion { kept ->
            tap(700f, WRITTEN_Y)
            assertTrue("cleared by inside tap", lassoMovesTheStroke(kept))
        }

    fun testScrollKeepsSelectionOnQuestion() =
        selectedOnQuestion { kept ->
            scroll()
            assertTrue("cleared by scroll", lassoMovesTheStroke(kept))
        }

    fun testPinchKeepsSelectionOnQuestion() =
        selectedOnQuestion { kept ->
            pinch()
            assertTrue("cleared by pinch", questionStrokeMoves(kept))
        }

    fun testPalmKeepsSelectionOnQuestion() =
        selectedOnQuestion { kept ->
            palmTap()
            assertTrue("cleared by palm", lassoMovesTheStroke(kept))
        }

    fun testFingerTapBesideRestingPalmKeepsSelectionOnQuestion() =
        selectedOnQuestion { kept ->
            fingerTapBesidePalm()
            assertTrue("cleared by tap beside palm", lassoMovesTheStroke(kept))
        }

    private fun selectedOnPage(check: (KeptStrokes) -> Unit) =
        onDocument { kept ->
            selectWritten(kept)
            check(kept)
        }

    private fun selectedOnQuestion(check: (KeptStrokes) -> Unit) =
        onQuestion { kept ->
            selectWritten(kept)
            check(kept)
        }

    private fun selectWritten(kept: KeptStrokes) {
        write()
        assertWholeStrokes(1, kept(1))
        penMode = PenMode.Lasso
        window.sendFast(ROUND_WRITTEN)
        // Wait out the 500 ms pen lockout before sending finger touches.
        SystemClock.sleep(PEN_GONE_MS)
    }

    private fun palmPx(): Float = 25f * (activity.resources.displayMetrics.xdpi / MM_PER_INCH)

    private fun finger(
        id: Int,
        x: Float,
        y: Float,
        touchMajor: Float = 0f,
    ) = Touch(id, MotionEvent.TOOL_TYPE_FINGER, x, y, touchMajor)

    private fun tap(
        x: Float,
        y: Float,
    ) {
        val touch = finger(0, x, y)
        window.send(MotionEvent.ACTION_DOWN, touch)
        window.send(MotionEvent.ACTION_UP, touch)
    }

    private fun scroll() {
        window.send(MotionEvent.ACTION_DOWN, finger(0, OUTSIDE_X, OUTSIDE_Y))
        window.send(MotionEvent.ACTION_MOVE, finger(0, OUTSIDE_X, OUTSIDE_Y + 200f))
        window.send(MotionEvent.ACTION_UP, finger(0, OUTSIDE_X, OUTSIDE_Y + 200f))
    }

    private fun pinch() {
        val first = finger(0, 500f, WRITTEN_Y)
        val second = finger(1, 900f, WRITTEN_Y)
        val wide = second.copy(x = 1100f)
        window.send(MotionEvent.ACTION_DOWN, first)
        window.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, 1), first, second)
        window.send(MotionEvent.ACTION_MOVE, first, wide)
        window.send(pointerAction(MotionEvent.ACTION_POINTER_UP, 1), first, wide)
        window.send(MotionEvent.ACTION_UP, first)
    }

    private fun palmTap() {
        val palm = finger(0, OUTSIDE_X, OUTSIDE_Y, touchMajor = palmPx())
        window.send(MotionEvent.ACTION_DOWN, palm)
        window.send(MotionEvent.ACTION_UP, palm)
    }

    private fun fingerTapBesidePalm() {
        val palm = finger(0, 200f, 400f, touchMajor = palmPx())
        val tap = finger(1, OUTSIDE_X, OUTSIDE_Y)
        window.send(MotionEvent.ACTION_DOWN, palm)
        window.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, 1), palm, tap)
        window.send(pointerAction(MotionEvent.ACTION_POINTER_UP, 1), palm, tap)
        window.send(MotionEvent.ACTION_UP, palm)
    }

    // A real pinch zooms the Question, so find the stroke where it is shown now before dragging it.
    private fun questionStrokeMoves(kept: KeptStrokes): Boolean {
        var stroke: Stroke? = null
        instrumentation.runOnMainSync {
            stroke =
                open.pad
                    .question(question)
                    .strokes
                    .single()
        }
        val drawn = checkNotNull(stroke)
        val place = scrolls[question]
        val scale = activity.window.decorView.width * place.zoom / Paper.WIDTH_PT
        val midX = (drawn.points.minOf { it.x } + drawn.points.maxOf { it.x }) / 2f
        val midY = (drawn.points.minOf { it.y } + drawn.points.maxOf { it.y }) / 2f
        val screenX = (midX - place.leftPt) * scale
        val screenY = (midY - place.topPt) * scale
        val before = drawn.points.minOf { it.y }
        window.send(MotionEvent.ACTION_DOWN, pen(screenX, screenY))
        window.send(MotionEvent.ACTION_MOVE, pen(screenX, screenY + 100f))
        window.send(MotionEvent.ACTION_UP, pen(screenX, screenY + 100f))
        kept(1)
        var after = before
        instrumentation.runOnMainSync {
            after =
                open.pad
                    .question(question)
                    .strokes
                    .single()
                    .points
                    .minOf { it.y }
        }
        return after - before > 50f / scale
    }

    private companion object {
        const val MM_PER_INCH = 25.4f
        const val PEN_GONE_MS = 700L
        const val OUTSIDE_X = 300f
        const val OUTSIDE_Y = 300f
    }
}
