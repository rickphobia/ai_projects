@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.view.MotionEvent
import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.viewer.QuestionPlace

/**
 * Resizing a Lasso selection by its bottom-right corner at 0.5x, 1x and 3x on a page and on a
 * Question, then undoing once, and moving a tiny selection by its middle.
 */
internal class LassoResizeTest : PenPageTest() {
    fun testResizeAndUndoOnPageAtHalfSize() = resizeAndUndoOnPage(scale = 0.5f)

    fun testResizeAndUndoOnPageAtFullSize() = resizeAndUndoOnPage(scale = 1f)

    fun testResizeAndUndoOnPageAtThreeTimesSize() = resizeAndUndoOnPage(scale = 3f)

    fun testResizeAndUndoOnQuestionAtHalfSize() = resizeAndUndoOnQuestion(zoom = 0.5f)

    fun testResizeAndUndoOnQuestionAtFullSize() = resizeAndUndoOnQuestion(zoom = 1f)

    fun testResizeAndUndoOnQuestionAtThreeTimesSize() = resizeAndUndoOnQuestion(zoom = 3f)

    fun testTinySelectionMovesByItsMiddleOnPage() =
        onDocument { kept ->
            val dotX = 500f
            val dotY = 500f
            window.send(MotionEvent.ACTION_DOWN, pen(dotX, dotY))
            window.send(MotionEvent.ACTION_UP, pen(dotX, dotY))
            val before = kept(1).single()
            penMode = PenMode.Lasso
            loop(dotX - 60f, dotY - 60f, dotX + 60f, dotY + 60f)

            drag(dotX, dotY, dotX, dotY + MOVE_PX)

            val after = kept(1).single()
            assertEquals("moved down", before.top + MOVE_PX, after.top, TOLERANCE_PX)
            assertEquals("same width", before.width, after.width, TOLERANCE_PX)
        }

    fun testTinySelectionMovesByItsMiddleOnQuestion() =
        onQuestion { kept ->
            val dotX = 500f
            val dotY = 500f
            window.send(MotionEvent.ACTION_DOWN, pen(dotX, dotY))
            window.send(MotionEvent.ACTION_UP, pen(dotX, dotY))
            val before = kept(1).single()
            penMode = PenMode.Lasso
            loop(dotX - 60f, dotY - 60f, dotX + 60f, dotY + 60f)

            drag(dotX, dotY, dotX, dotY + MOVE_PX)

            val after = kept(1).single()
            assertEquals("moved down", before.top + MOVE_PX, after.top, TOLERANCE_PX)
            assertEquals("same width", before.width, after.width, TOLERANCE_PX)
        }

    private fun resizeAndUndoOnPage(scale: Float) =
        onDocumentAt(pageAt(left = 0f, top = 0f, scale), { it() }) { kept ->
            write()
            val before = kept(1).single()
            assertWholeStrokes(1, listOf(before))
            penMode = PenMode.Lasso
            window.sendFast(ROUND_WRITTEN)

            val cornerX = 900f + SELECTION_MARGIN_PT * scale
            val cornerY = WRITTEN_Y + SELECTION_MARGIN_PT * scale
            drag(cornerX, cornerY, cornerX + RESIZE_DRAG_PX, cornerY)

            val resized = kept(1).single()
            assertTrue("resized wider: $before -> $resized", resized.width > before.width + RESIZE_DRAG_PX / 2)

            instrumentation.runOnMainSync { ink.undo() }
            val undone = kept(1).single()
            assertEquals("first size back", before.width, undone.width, TOLERANCE_PX)
        }

    private fun resizeAndUndoOnQuestion(zoom: Float) {
        opensAt = checkNotNull(QuestionPlace.of(topPt = 0f, leftPt = 0f, zoom = zoom))
        onQuestion { kept ->
            val place = scrolls[question]
            val ppp = activity.window.decorView.width * place.zoom / Paper.WIDTH_PT

            fun sx(xPt: Float) = (xPt - place.leftPt) * ppp

            fun sy(yPt: Float) = (yPt - place.topPt) * ppp

            // Keep stroke, loop and drag inside the viewport even when zoomed in to 3x.
            window.send(MotionEvent.ACTION_DOWN, pen(sx(50f), sy(60f)))
            window.send(MotionEvent.ACTION_MOVE, pen(sx(90f), sy(60f)))
            window.send(MotionEvent.ACTION_UP, pen(sx(130f), sy(60f)))
            val before = kept(1).single()

            penMode = PenMode.Lasso
            loop(sx(40f), sy(40f), sx(140f), sy(80f))

            val cornerX = sx(130f + SELECTION_MARGIN_PT)
            val cornerY = sy(60f + SELECTION_MARGIN_PT)
            drag(cornerX, cornerY, cornerX + 40f * ppp, cornerY)

            val resized = kept(1).single()
            assertTrue("resized wider: $before -> $resized", resized.width > before.width + 20f * ppp)

            instrumentation.runOnMainSync {
                open.pad.undo(question)
                open.revision++
            }
            val undone = kept(1).single()
            assertEquals("first size back", before.width, undone.width, TOLERANCE_PX)
        }
    }

    private fun loop(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ) = window.sendFast(
        listOf(pen(left, top), pen(right, top), pen(right, bottom), pen(left, bottom)),
    )

    private fun drag(
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
    ) {
        window.send(MotionEvent.ACTION_DOWN, pen(fromX, fromY))
        window.send(MotionEvent.ACTION_MOVE, pen(toX, toY))
        window.send(MotionEvent.ACTION_UP, pen(toX, toY))
    }

    private companion object {
        const val RESIZE_DRAG_PX = 200f
        const val MOVE_PX = 100f
    }
}
