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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.MainActivity

// Runs on Android because the wheel's step and the event's way to the list are the system's.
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
            turnWheel(notches = -1f)
            instrumentation.waitForIdleSync()
            assertFalse("the wheel stops the list", list.isScrollInProgress)
            val before = place(list)
            assertTrue("it was moving", before > 0)
            turnWheel(notches = -1f)
            instrumentation.waitForIdleSync()
            val step = ViewConfiguration.get(activity).scaledVerticalScrollFactor
            assertEquals(before + step, place(list), 1f)
            turnWheel(notches = 1f)
            instrumentation.waitForIdleSync()
            assertEquals(before, place(list), 1f)
        } finally {
            activity.finish()
        }
    }

    private fun place(list: LazyListState): Float {
        val row = ROW_DP * instrumentation.targetContext.resources.displayMetrics.density
        return list.firstVisibleItemIndex * row + list.firstVisibleItemScrollOffset
    }

    private fun turnWheel(notches: Float) {
        val now = SystemClock.uptimeMillis()
        val pointer = PointerProperties().apply { toolType = MotionEvent.TOOL_TYPE_MOUSE }
        val at =
            PointerCoords().apply {
                x = AT_PX
                y = AT_PX
                setAxisValue(MotionEvent.AXIS_VSCROLL, notches)
            }
        val mouse = InputDevice.SOURCE_MOUSE
        val scroll = MotionEvent.ACTION_SCROLL
        val event = MotionEvent.obtain(now, now, scroll, 1, arrayOf(pointer), arrayOf(at), 0, 0, 1f, 1f, 0, 0, mouse, 0)
        assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true))
        event.recycle()
    }

    private companion object {
        const val ROWS = 1_000
        const val ROW_DP = 100
        const val FAR_PX = 50_000f
        const val MOVING_MS = 150L
        const val AT_PX = 500f
    }
}
