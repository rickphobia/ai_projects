@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.viewer

import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.InputDevice
import android.view.MotionEvent
import android.view.MotionEvent.PointerCoords
import android.view.MotionEvent.PointerProperties
import android.view.ViewConfiguration
import androidx.activity.compose.setContent
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.MainActivity

// Runs on Android because the wheel's step and the event's way through the window are the system's.
class MouseWheelTest : InstrumentationTestCase() {
    fun testANotchDownMovesOneStepAndStopsAMovingList() {
        val list = LazyListState()
        val activity = launchActivity(instrumentation.targetContext.packageName, MainActivity::class.java, null)
        try {
            instrumentation.runOnMainSync {
                activity.setContent {
                    Box(Modifier.fillMaxSize().mouseWheel(list)) {
                        LazyColumn(state = list, userScrollEnabled = false) {
                            items(ROWS) { Box(Modifier.height(ROW_DP.dp)) }
                        }
                    }
                    // Stands in for a fling: a long way to go, and cancelled the same way.
                    LaunchedEffect(Unit) { list.animateScrollBy(FAR_PX) }
                }
            }
            SystemClock.sleep(MOVING_MS)
            turnWheel(activity, notches = -1f)
            assertFalse("the wheel stops the list", list.isScrollInProgress)
            val before = place(list)
            assertTrue("it was moving", before > 0)
            turnWheel(activity, notches = -1f)
            val step = ViewConfiguration.get(activity).scaledVerticalScrollFactor
            assertEquals(before + step, place(list), 1f)
            turnWheel(activity, notches = 1f)
            assertEquals(before, place(list), 1f)
        } finally {
            activity.finish()
        }
    }

    fun testTheWheelMovesOnlyTheSideUnderThePointer() {
        val left = LazyListState()
        val right = LazyListState()
        val activity = launchActivity(instrumentation.targetContext.packageName, MainActivity::class.java, null)
        try {
            instrumentation.runOnMainSync {
                activity.setContent {
                    Row(Modifier.fillMaxSize()) {
                        for (list in listOf(left, right)) {
                            Box(Modifier.weight(1f).fillMaxHeight().mouseWheel(list)) {
                                LazyColumn(state = list) { items(ROWS) { Box(Modifier.height(ROW_DP.dp)) } }
                            }
                        }
                    }
                }
            }
            SystemClock.sleep(FRAMES_MS)
            turnWheel(activity, notches = -1f)
            val before = place(left)
            assertTrue("the left side moved", before > 0)
            turnWheel(activity, notches = -1f, x = activity.window.decorView.width - AT_PX)
            assertEquals("the left side stays", before, place(left), 0f)
            assertEquals(before, place(right), 1f)
        } finally {
            activity.finish()
        }
    }

    private fun place(list: LazyListState): Float {
        val row = ROW_DP * instrumentation.targetContext.resources.displayMetrics.density
        return list.firstVisibleItemIndex * row + list.firstVisibleItemScrollOffset
    }

    private fun turnWheel(
        activity: MainActivity,
        notches: Float,
        x: Float = AT_PX,
    ) {
        val now = SystemClock.uptimeMillis()
        val pointer = PointerProperties().apply { toolType = MotionEvent.TOOL_TYPE_MOUSE }
        val at =
            PointerCoords().apply {
                this.x = x
                y = AT_PX
                setAxisValue(MotionEvent.AXIS_VSCROLL, notches)
            }
        val mouse = InputDevice.SOURCE_MOUSE
        val scroll = MotionEvent.ACTION_SCROLL
        val event = MotionEvent.obtain(now, now, scroll, 1, arrayOf(pointer), arrayOf(at), 0, 0, 1f, 1f, 0, 0, mouse, 0)
        instrumentation.runOnMainSync { activity.dispatchGenericMotionEvent(event) }
        event.recycle()
        // The list scrolls and is laid out in the frames after.
        SystemClock.sleep(FRAMES_MS)
    }

    private companion object {
        const val ROWS = 1_000
        const val ROW_DP = 100
        const val FAR_PX = 50_000f
        const val MOVING_MS = 150L
        const val FRAMES_MS = 500L
        const val AT_PX = 500f
    }
}
