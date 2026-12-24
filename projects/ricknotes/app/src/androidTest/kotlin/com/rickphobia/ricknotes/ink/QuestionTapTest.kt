@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.os.SystemClock
import android.view.MotionEvent
import com.rickphobia.ricknotes.core.touch.FingerGestures

/** Two- and three-finger taps on a Question. CI doesn't run device tests, so run this on the emulator. */
internal class QuestionTapTest : PenPageTest() {
    fun testTwoFingersUndoOneStepAndThreeRedoIt() =
        tapping(FingerGestures(twoFingerTapUndo = true, threeFingerTapRedo = true)) { kept ->
            write()
            write()
            assertEquals(2, kept(2).size)
            tap(fingers = 2)
            assertEquals("one step", 1, kept(1).size)
            tap(fingers = 3)
            assertEquals("and back", 2, kept(2).size)
            repeat(3) { tap(fingers = 2) }
            assertNoInk(kept)
        }

    fun testWithTheSwitchesOffATapChangesNothing() =
        tapping(FingerGestures()) { kept ->
            write()
            kept(1)
            tap(fingers = 2)
            tap(fingers = 3)
            assertWholeStrokes(1, kept(1))
        }

    fun testATapWhileThePenIsNearChangesNothing() =
        tapping(FingerGestures(twoFingerTapUndo = true)) { kept ->
            write()
            kept(1)
            window.send(MotionEvent.ACTION_HOVER_ENTER, pen(600f))
            window.send(MotionEvent.ACTION_HOVER_EXIT, pen(600f))
            tap(fingers = 2, waitMs = 0)
            assertWholeStrokes(1, kept(1))
        }

    fun testAPinchUndoesNothing() =
        tapping(FingerGestures(twoFingerTapUndo = true)) { kept ->
            write()
            kept(1)
            SystemClock.sleep(PEN_GONE_MS)
            window.send(MotionEvent.ACTION_DOWN, finger(0))
            window.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, 1), finger(0), finger(1))
            window.send(MotionEvent.ACTION_MOVE, finger(0), finger(1).copy(x = 1400f))
            window.send(pointerAction(MotionEvent.ACTION_POINTER_UP, 1), finger(0), finger(1).copy(x = 1400f))
            window.send(MotionEvent.ACTION_UP, finger(0))
            assertEquals(1, kept(1).size)
        }

    private fun tapping(
        switchedOn: FingerGestures,
        check: (KeptStrokes) -> Unit,
    ) {
        gestures = switchedOn
        onQuestion(check)
    }

    private fun tap(
        fingers: Int,
        waitMs: Long = PEN_GONE_MS,
    ) {
        SystemClock.sleep(waitMs)
        val all = Array(fingers, ::finger)
        window.send(MotionEvent.ACTION_DOWN, all[0])
        for (last in 1 until fingers) {
            window.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, last), *all.copyOf(last + 1).requireNoNulls())
        }
        for (last in fingers - 1 downTo 1) {
            window.send(pointerAction(MotionEvent.ACTION_POINTER_UP, last), *all.copyOf(last + 1).requireNoNulls())
        }
        window.send(MotionEvent.ACTION_UP, all[0])
    }

    private fun finger(id: Int) = Touch(id, MotionEvent.TOOL_TYPE_FINGER, 500f + 300f * id, 300f)

    private companion object {
        // Longer than fingers are ignored after the pen was last near.
        const val PEN_GONE_MS = 700L
    }
}
