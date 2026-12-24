package com.rickphobia.ricknotes.ink

import android.view.MotionEvent

/**
 * What a page does with a touch Compose keeps from it after a hover jumped between the two pages: the pen's comes
 * through once, a palm's not at all. Which of the two pages is left out is Compose's choice, so each kind of page is
 * tested on both sides.
 */
internal class UnheardLandingTest : SplitPenTest() {
    fun testLeftDocument() = onDocumentAt(PAGE, onTheLeft) { everyLanding(it, LEFT) }

    fun testRightDocument() = onDocumentAt(PAGE, onTheRight) { everyLanding(it, RIGHT) }

    fun testLeftRedoPad() = onRedoPadAt(onTheLeft) { everyLanding(it, LEFT) }

    fun testRightRedoPad() = onRedoPadAt(onTheRight) { everyLanding(it, RIGHT) }

    fun testLeftQuestion() = onQuestionAt(HALF, onTheLeft) { everyLanding(it, LEFT) }

    fun testRightQuestion() = onQuestionAt(HALF, onTheRight) { everyLanding(it, RIGHT) }

    private fun everyLanding(
        kept: KeptStrokes,
        side: Side,
    ) {
        val palm = PALM.copy(x = side.penX + 600f)

        jump(side)
        window.send(MotionEvent.ACTION_DOWN, palm)
        window.send(MotionEvent.ACTION_MOVE, palm.copy(y = palm.y + 50f))
        window.send(MotionEvent.ACTION_UP, palm.copy(y = palm.y + 50f))
        assertNoInk(kept)

        jump(side)
        window.send(MotionEvent.ACTION_DOWN, pen(side.penX, WRITTEN_Y))
        window.send(MotionEvent.ACTION_MOVE, pen(side.penX + 200f, WRITTEN_Y))
        window.send(MotionEvent.ACTION_CANCEL, pen(side.penX + 200f, WRITTEN_Y))
        assertNoInk(kept)

        jump(side)
        window.send(MotionEvent.ACTION_DOWN, palm)
        strokeBeside(palm, side.penX, WRITTEN_Y)
        window.send(MotionEvent.ACTION_UP, palm)
        assertWholeStrokes(1, kept(1))

        jump(side)
        window.send(MotionEvent.ACTION_DOWN, pen(side.penX, WRITTEN_Y))
        window.send(MotionEvent.ACTION_MOVE, pen(side.penX + 200f, WRITTEN_Y))
        window.send(MotionEvent.ACTION_UP, pen(side.penX + 400f, WRITTEN_Y))
        assertWholeStrokes(2, kept(2))

        // Lifted where it landed, with nothing in between: as much ink as without the jump.
        tap(side)
        val afterATap = kept(3).size
        jump(side)
        tap(side)
        assertEquals("a tap after the jump", 2 * afterATap - 2, kept(2 * afterATap - 2).size)
        assertEquals("no ink on the other page", 0, other.size)
    }

    private fun tap(side: Side) {
        window.send(MotionEvent.ACTION_DOWN, pen(side.penX, WRITTEN_Y))
        window.send(MotionEvent.ACTION_UP, pen(side.penX, WRITTEN_Y))
    }

    private fun jump(side: Side) {
        val far = if (side == LEFT) RIGHT else LEFT
        for (x in listOf(side.penX, far.penX, side.penX)) window.send(MotionEvent.ACTION_HOVER_MOVE, pen(x, WRITTEN_Y))
    }
}
