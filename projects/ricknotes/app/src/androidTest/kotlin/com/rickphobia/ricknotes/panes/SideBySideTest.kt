@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.panes

import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.rickphobia.ricknotes.MainActivity
import com.rickphobia.ricknotes.core.scratch.WritingSide
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.ink.Touch
import com.rickphobia.ricknotes.ink.WindowTouches
import com.rickphobia.ricknotes.ink.pen
import com.rickphobia.ricknotes.ink.pointerAction
import com.rickphobia.ricknotes.viewer.UndoHistory
import com.rickphobia.ricknotes.viewer.UndoSides
import com.rickphobia.ricknotes.viewer.noteUse

// Two empty sides with the drag bar between them, on a screen wider than tall. A tap on a side changes its ink.
class SideBySideTest : InstrumentationTestCase() {
    private val settings = NoSettings()
    private val share = SideShare("test", settings)
    private val sides = UndoSides()
    private lateinit var window: WindowTouches
    private val screen get() = instrumentation.targetContext.resources.displayMetrics
    private val widthDp get() = screen.widthPixels / screen.density
    private val shown get() = share.on(widthDp)
    private val bar get() = screen.widthPixels * shown

    fun testAFingerDragsTheBarTwiceAndADoubleTapMakesItEqual() =
        onSides {
            drag(FINGER, by = -400f)
            assertEquals("first", at(-400f), shown, SLOP)
            drag(FINGER, by = 200f)
            assertEquals("second", at(-200f), shown, SLOP)
            assertEquals("kept", shown.toString(), settings.values["side_share_test"])
            repeat(2) {
                window.send(MotionEvent.ACTION_DOWN, FINGER.copy(x = bar))
                window.send(MotionEvent.ACTION_UP, FINGER.copy(x = bar))
                SystemClock.sleep(BETWEEN_TAPS_MS)
            }
            SystemClock.sleep(SETTLE_MS)
            assertEquals("equal", 0.5f, shown)
        }

    fun testThePenDoesNotDragTheBar() =
        onSides {
            drag(pen(bar), by = -400f)
            assertEquals(0.5f, shown)
        }

    fun testAPalmOnTheBarDoesNotDragItWhileThePenWrites() =
        onSides {
            val nib = pen(PAGE_X)
            window.send(MotionEvent.ACTION_DOWN, nib)
            window.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, 1), nib, FINGER.copy(x = bar))
            repeat(STEPS) { window.send(MotionEvent.ACTION_MOVE, nib, FINGER.copy(x = bar - it * STEP_PX)) }
            window.send(pointerAction(MotionEvent.ACTION_POINTER_UP, 0), nib, FINGER)
            repeat(STEPS) { window.send(MotionEvent.ACTION_MOVE, FINGER.copy(x = bar - it * STEP_PX)) }
            window.send(MotionEvent.ACTION_UP, FINGER)
            assertEquals(0.5f, shown)
        }

    fun testThePenOrAFingerThatChangesASideUsesIt() =
        onSides {
            tap(pen(QUESTION_X))
            assertEquals("the pen", WritingSide.SCRATCH_PAD, used())
            // It lifts off the side, as a lift on it would be a tap.
            drag(FINGER.copy(x = PAGE_X), by = QUESTION_X - PAGE_X)
            assertEquals("a finger that only moves", WritingSide.SCRATCH_PAD, used())
            tap(FINGER.copy(x = PAGE_X))
            assertEquals("a finger that changes the ink", WritingSide.PAGE, used())
            tap(FINGER.copy(x = QUESTION_X))
            assertEquals("and on the other side", WritingSide.SCRATCH_PAD, used())
        }

    private fun at(offsetPx: Float) = 0.5f + offsetPx / screen.widthPixels

    private fun used(): WritingSide {
        SystemClock.sleep(SETTLE_MS)
        val showing = WritingSide.entries.associateWith { UndoHistory(false, false, { true }, {}) }
        return showing.entries.first { it.value === sides.history(showing) }.key
    }

    private fun tap(touch: Touch) {
        window.send(MotionEvent.ACTION_DOWN, touch)
        window.send(MotionEvent.ACTION_UP, touch)
    }

    private fun drag(
        touch: Touch,
        by: Float,
    ) {
        val from = if (touch == FINGER) bar else touch.x
        window.send(MotionEvent.ACTION_DOWN, touch.copy(x = from))
        for (step in 1..STEPS) window.send(MotionEvent.ACTION_MOVE, touch.copy(x = from + by * step / STEPS))
        window.send(MotionEvent.ACTION_UP, touch.copy(x = from + by))
        SystemClock.sleep(SETTLE_MS)
    }

    private fun onSides(test: () -> Unit) {
        val activity = launchActivity(instrumentation.targetContext.packageName, MainActivity::class.java, null)
        try {
            instrumentation.runOnMainSync {
                activity.setContent { SideBySide(share, { Side(WritingSide.PAGE) }, { Side(WritingSide.SCRATCH_PAD) }) }
            }
            SystemClock.sleep(SETTLE_MS)
            window = WindowTouches(instrumentation, activity)
            test()
        } finally {
            activity.finish()
        }
    }

    @Composable
    private fun Side(side: WritingSide) {
        val revision = remember { mutableIntStateOf(0) }
        Box(Modifier.noteUse(sides, side) { revision.intValue }) {
            Box(Modifier.fillMaxSize().clickable { revision.intValue++ })
        }
    }

    private class NoSettings :
        SettingsSource,
        SettingsStore {
        val values = mutableMapOf<String, String>()

        override fun read(key: String) = values[key]

        override fun write(
            key: String,
            value: String,
        ) {
            values[key] = value
        }
    }

    private companion object {
        val FINGER = Touch(0, MotionEvent.TOOL_TYPE_FINGER, 0f, 500f)
        const val PAGE_X = 400f
        const val QUESTION_X = 2_100f
        const val STEPS = 12
        const val STEP_PX = 20f
        const val SETTLE_MS = 700L
        const val BETWEEN_TAPS_MS = 60L

        // The finger moves this far, as a share of the width, before the drag starts.
        const val SLOP = 0.02f
    }
}
