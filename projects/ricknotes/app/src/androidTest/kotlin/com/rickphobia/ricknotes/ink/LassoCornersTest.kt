@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.view.MotionEvent

/**
 * A Lasso loop drawn fast: Android hands over several of the pen's points in one move, and every one of
 * them is part of the loop. CI doesn't run device tests, so run this on the emulator.
 */
internal class LassoCornersTest : PenPageTest() {
    fun testLoopKeepsTheCornersInsideOneMove() = selectsWithBatchedCorners(pixelsPerPoint = 1f)

    fun testLoopKeepsItsCornersAtHalfSize() = selectsWithBatchedCorners(pixelsPerPoint = 0.5f)

    fun testLoopKeepsItsCornersAtThreeTimesTheSize() = selectsWithBatchedCorners(pixelsPerPoint = 3f)

    fun testLoopKeepsThePointWhereThePenLifts() =
        onDocument { kept ->
            writeThenPickTheLasso(kept)
            // Without the last corner the loop is a triangle, with a third of the stroke in it.
            window.send(MotionEvent.ACTION_DOWN, pen(450f, WRITTEN_Y + 50f))
            window.send(MotionEvent.ACTION_MOVE, pen(450f, WRITTEN_Y - 200f))
            window.send(MotionEvent.ACTION_MOVE, pen(950f, WRITTEN_Y - 200f))
            window.send(MotionEvent.ACTION_UP, pen(950f, WRITTEN_Y + 50f))
            assertEquals("strokes in a loop that reaches where the pen lifted", 1, strokesSelected())
        }

    fun testAQuestionsLoopKeepsTheCornersInsideOneMove() =
        onQuestion { kept ->
            writeThenPickTheLasso(kept)
            loopInOneMove()
            assertTrue("the loop selects", lassoMovesTheStroke(kept))
        }

    fun testAQuestionsDragEndsAtTheNewestPointOfItsMove() =
        onQuestion { kept ->
            writeThenPickTheLasso(kept)
            loopInOneMove()
            dragInOneMove()
            assertDragged(kept)
        }

    fun testADragEndsAtTheNewestPointOfItsMove() =
        onDocument { kept ->
            writeThenPickTheLasso(kept)
            loopInOneMove()
            dragInOneMove()
            assertDragged(kept)
        }

    private fun dragInOneMove() =
        window.sendFast(
            listOf(pen(700f, WRITTEN_Y), pen(900f, WRITTEN_Y - 300f), pen(800f, WRITTEN_Y - 200f)),
        )

    private fun assertDragged(kept: KeptStrokes) {
        val moved = kept(1).single()
        assertEquals("across: $moved", 600f, moved.left, TOLERANCE_PX)
        assertEquals("down: $moved", WRITTEN_Y - 200f, moved.top, TOLERANCE_PX)
    }

    private fun selectsWithBatchedCorners(pixelsPerPoint: Float) =
        onDocumentAt(pageAt(left = 100f, top = -300f, pixelsPerPoint), { it() }) { kept ->
            writeThenPickTheLasso(kept)
            loopInOneMove()
            assertEquals("strokes in the loop", 1, strokesSelected())
        }

    // A loop round no strokes still selects its rectangle, so `lassoSelects` isn't enough here.
    private fun strokesSelected(): Int {
        var count = 0
        instrumentation.runOnMainSync {
            count =
                ink.lasso.selection
                    ?.ids
                    .orEmpty()
                    .size
        }
        return count
    }

    private fun writeThenPickTheLasso(kept: KeptStrokes) {
        write()
        assertWholeStrokes(1, kept(1))
        penMode = PenMode.Lasso
    }

    private fun loopInOneMove() {
        window.sendFast(ROUND_WRITTEN)
    }
}
