package com.rickphobia.ricknotes.panes

import android.app.UiAutomation
import android.os.SystemClock
import android.view.MotionEvent
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.ink.PALM
import com.rickphobia.ricknotes.ink.TurnHold
import com.rickphobia.ricknotes.ink.WindowTouches
import com.rickphobia.ricknotes.ink.pen
import com.rickphobia.ricknotes.ink.pointerAction
import java.io.File

/**
 * The screen holds still while the pen is near. Runs on Android because Android decides which requests to hold the
 * screen it obeys. Starts wider than tall, as the emulator's tablet is made.
 */
class TurnHoldOnDeviceTest : PaneScreenTestCase() {
    private val automation get() = instrumentation.uiAutomation
    private val touches by lazy { WindowTouches(instrumentation, activity) }

    override fun setUp() {
        super.setUp()
        tip(UiAutomation.ROTATION_FREEZE_0)
        SystemClock.sleep(SETTLE_MS)
    }

    override fun tearDown() {
        tip(UiAutomation.ROTATION_FREEZE_0)
        super.tearDown()
    }

    fun testNoStrokeIsLostInTenTips() =
        onPanes {
            val session = checkNotNull(InkSessions.session(File(folder, FIRST))) { "not open" }
            repeat(TIPS) { number ->
                write(FIRST_Y + number * LINE_PX) {
                    tip(
                        if (number % 2 ==
                            0
                        ) {
                            TIPPED
                        } else {
                            UiAutomation.ROTATION_FREEZE_0
                        },
                    )
                }
                SystemClock.sleep(BETWEEN_WORDS_MS)
                assertEquals("turned at tip $number", 0, rotation())
                assertEquals("strokes after tip $number", number + 1, session.strokes.size)
            }
            val widths = session.strokes.map { stroke -> stroke.points.maxOf { it.x } - stroke.points.minOf { it.x } }
            assertTrue("whole strokes: $widths", widths.max() - widths.min() < 1f)

            tip(TIPPED)
            assertTurnsOnceLeft()
        }

    fun testAHoveringPenHoldsUntilItLeaves() =
        onPanes {
            touches.send(MotionEvent.ACTION_HOVER_ENTER, pen(X))
            tip(TIPPED)
            SystemClock.sleep(TurnHold.LEFT_FOR_MS + SETTLE_MS)
            assertEquals("turned under a hovering pen", 0, rotation())

            touches.send(MotionEvent.ACTION_HOVER_EXIT, pen(X))
            assertTurnsOnceLeft()
        }

    fun testAPalmThatLiftsLeavesTheHoldAndOneThatStaysDoesNotKeepIt() =
        onPanes {
            touches.send(MotionEvent.ACTION_DOWN, PALM)
            touches.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, 1), PALM, pen(X))
            touches.send(pointerAction(MotionEvent.ACTION_POINTER_UP, 0), PALM, pen(X))
            tip(TIPPED)
            SystemClock.sleep(TurnHold.LEFT_FOR_MS + SETTLE_MS)
            assertEquals("turned while the pen was down", 0, rotation())

            touches.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, 0), PALM, pen(X))
            touches.send(pointerAction(MotionEvent.ACTION_POINTER_UP, 1), PALM, pen(X))
            assertTurnsOnceLeft()
            touches.send(MotionEvent.ACTION_CANCEL, PALM)
        }

    fun testAFingerHoldsNothing() =
        onPanes {
            touches.send(MotionEvent.ACTION_DOWN, PALM)
            tip(TIPPED)
            SystemClock.sleep(SETTLE_MS)
            assertEquals("turned", 1, rotation())
            touches.send(MotionEvent.ACTION_CANCEL, PALM)
        }

    private fun assertTurnsOnceLeft() {
        assertEquals("turned at once", 0, rotation())
        SystemClock.sleep(TurnHold.LEFT_FOR_MS + SETTLE_MS)
        assertEquals("turned once the pen had left", 1, rotation())
    }

    private fun write(
        y: Float,
        halfway: () -> Unit,
    ) {
        touches.send(MotionEvent.ACTION_DOWN, pen(X, y))
        for (step in 1..STEPS) {
            if (step == STEPS / 2) halfway()
            touches.send(MotionEvent.ACTION_MOVE, pen(X + step * STEP_PX, y))
        }
        touches.send(MotionEvent.ACTION_UP, pen(X + STEPS * STEP_PX, y))
    }

    private fun tip(rotation: Int) = assertTrue("tipped", automation.setRotation(rotation))

    private fun rotation() = checkNotNull(activity.display).rotation

    private companion object {
        const val TIPPED = UiAutomation.ROTATION_FREEZE_90
        const val TIPS = 10
        const val X = 600f
        const val FIRST_Y = 500f
        const val LINE_PX = 60f
        const val STEPS = 40
        const val STEP_PX = 10f
        const val BETWEEN_WORDS_MS = 700L
    }
}
