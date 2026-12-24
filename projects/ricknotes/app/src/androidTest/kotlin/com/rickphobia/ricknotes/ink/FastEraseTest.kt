@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.view.MotionEvent
import com.rickphobia.ricknotes.core.touch.FingerGestures

/**
 * An erase so fast that Android hands over several of its points in one move: it takes every stroke it crosses and
 * no other. CI doesn't run device tests, so run this on the emulator.
 */
internal class FastEraseTest : PenPageTest() {
    fun testThePenTakesTheStrokeItsCornerCrosses() = onDocument { takesWhatItCrosses(it, CORNER_ACROSS_WRITTEN) }

    fun testThePenDoesAtHalfSize() = penAt(pixelsPerPoint = 0.5f)

    fun testThePenDoesAtThreeTimesTheSize() = penAt(pixelsPerPoint = 3f)

    fun testAFingerTakesTheStrokeItsCornerCrosses() {
        gestures = FingerGestures(fingerErase = true)
        onDocument { takesWhatItCrosses(it, CORNER_ACROSS_WRITTEN.byFinger()) }
    }

    fun testTheQuestionsEraserTakesTheStrokeItsCornerCrosses() =
        onQuestion { takesWhatItCrosses(it, CORNER_ACROSS_WRITTEN) }

    fun testThePenLeavesAStrokeItGoesRound() = onDocument { leavesWhatItGoesRound(it, ROUND_THE_END) }

    fun testAFingerLeavesAStrokeItGoesRound() {
        gestures = FingerGestures(fingerErase = true)
        onDocument { leavesWhatItGoesRound(it, ROUND_THE_END.byFinger()) }
    }

    fun testTheQuestionsEraserLeavesAStrokeItGoesRound() = onQuestion { leavesWhatItGoesRound(it, ROUND_THE_END) }

    fun testThePenErasesToWhereItLifts() = onDocument { erasesToTheLift(it, ACROSS_WRITTEN) }

    fun testAFingerErasesToWhereItLifts() {
        gestures = FingerGestures(fingerErase = true)
        onDocument { erasesToTheLift(it, ACROSS_WRITTEN.byFinger()) }
    }

    fun testACancelledEraseLeavesTheStroke() =
        onDocument { kept ->
            writeThenPickTheEraser(kept)
            window.send(MotionEvent.ACTION_DOWN, CORNER_ACROSS_WRITTEN.first())
            window.sendBatched(CORNER_ACROSS_WRITTEN.drop(1))
            val last = CORNER_ACROSS_WRITTEN.last()
            window.send(MotionEvent.ACTION_CANCEL, last, flags = MotionEvent.FLAG_CANCELED)
            assertWholeStrokes(1, kept(1))
        }

    fun testOneUndoBringsBackAllOneEraseTook() =
        onDocument { kept ->
            writeThreeThenErase(kept)
            instrumentation.runOnMainSync { ink.undo() }
            assertWholeStrokes(3, kept(3))
        }

    fun testOneUndoBringsBackAllOneEraseTookOnAQuestion() =
        onQuestion { kept ->
            writeThreeThenErase(kept)
            instrumentation.runOnMainSync { open.pad.undo(question) }
            assertWholeStrokes(3, kept(3))
        }

    private fun penAt(pixelsPerPoint: Float) =
        onDocumentAt(pageAt(left = 100f, top = -300f, pixelsPerPoint), { it() }) {
            takesWhatItCrosses(it, CORNER_ACROSS_WRITTEN)
        }

    private fun takesWhatItCrosses(
        kept: KeptStrokes,
        path: List<Touch>,
    ) {
        writeThenPickTheEraser(kept)
        window.sendFast(path)
        assertNoInk(kept)
    }

    private fun leavesWhatItGoesRound(
        kept: KeptStrokes,
        path: List<Touch>,
    ) {
        writeThenPickTheEraser(kept)
        window.sendFast(path)
        assertWholeStrokes(1, kept(1))
    }

    private fun erasesToTheLift(
        kept: KeptStrokes,
        path: List<Touch>,
    ) {
        writeThenPickTheEraser(kept)
        window.send(MotionEvent.ACTION_DOWN, path.first())
        window.send(MotionEvent.ACTION_UP, path.last())
        assertNoInk(kept)
    }

    private fun writeThreeThenErase(kept: KeptStrokes) {
        repeat(3) { write() }
        assertWholeStrokes(3, kept(3))
        penMode = PenMode.Erase
        window.sendFast(CORNER_ACROSS_WRITTEN)
        assertNoInk(kept)
    }

    private fun writeThenPickTheEraser(kept: KeptStrokes) {
        write()
        assertWholeStrokes(1, kept(1))
        penMode = PenMode.Erase
    }

    private companion object {
        /** From above the stroke [write] leaves to below it, round its end: straight across would cross it. */
        val ROUND_THE_END =
            listOf(
                pen(850f, WRITTEN_Y - 100f),
                pen(1000f, WRITTEN_Y - 100f),
                pen(1000f, WRITTEN_Y + 100f),
                pen(850f, WRITTEN_Y + 100f),
            )

        fun List<Touch>.byFinger() = map { it.copy(id = 0, toolType = MotionEvent.TOOL_TYPE_FINGER) }
    }
}
