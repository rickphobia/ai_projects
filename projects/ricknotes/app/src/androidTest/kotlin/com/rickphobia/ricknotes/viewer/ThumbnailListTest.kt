@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.viewer

import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.MainActivity
import com.rickphobia.ricknotes.core.ink.PageId

// Runs on Android because which rows are in view is only known once they are laid out.
class ThumbnailListTest : InstrumentationTestCase() {
    fun testOnlyThumbnailsInViewAreAskedForOn100Pages() {
        val pages = List(100) { DocumentPage(PageId.ofPdfPage(it), PageSize(595, 842), it, background = null) }
        val asked = mutableSetOf<Int>()
        val current = mutableIntStateOf(0)
        val activity = launchActivity(instrumentation.targetContext.packageName, MainActivity::class.java, null)
        try {
            instrumentation.runOnMainSync {
                activity.setContent {
                    Box(Modifier.size(WIDTH_DP.dp, HEIGHT_DP.dp)) {
                        ThumbnailList(pages, current.intValue, onPick = {}) { page ->
                            asked.add(checkNotNull(page.pdfIndex))
                            null
                        }
                    }
                }
            }
            SystemClock.sleep(FRAMES_MS)
            assertTrue("the first rows, not $asked", 0 in asked && asked.size <= ROWS_NEAR_VIEW)
            asked.clear()
            instrumentation.runOnMainSync { current.intValue = 60 }
            SystemClock.sleep(FRAMES_MS)
            assertTrue("the page jumped to comes into view: $asked", 60 in asked)
            assertTrue("none of the pages passed over: $asked", asked.none { it in ROWS_NEAR_VIEW until 60 - 1 })
        } finally {
            activity.finish()
        }
    }

    fun testATapThatStopsAMovingListPicksNothingAndTheNextOneDoes() {
        val pages = List(100) { DocumentPage(PageId.ofPdfPage(it), PageSize(595, 842), it, background = null) }
        val picked = mutableListOf<PageId>()
        val asked = mutableSetOf(0)
        val activity = launchActivity(instrumentation.targetContext.packageName, MainActivity::class.java, null)
        try {
            instrumentation.runOnMainSync {
                activity.setContent {
                    Box(Modifier.size(WIDTH_DP.dp, HEIGHT_DP.dp)) {
                        ThumbnailList(pages, current = 0, onPick = { picked.add(it) }) { page ->
                            asked.add(checkNotNull(page.pdfIndex))
                            null
                        }
                    }
                }
            }
            SystemClock.sleep(FRAMES_MS)
            repeat(FLICKS) {
                touch(fromY = FLICK_LOW_PX, toY = FLICK_HIGH_PX)
                SystemClock.sleep(FLINGING_MS)
                touch(fromY = FLICK_HIGH_PX, toY = FLICK_HIGH_PX)
            }
            assertEquals("stopping the list picked pages", emptyList<PageId>(), picked)
            val furthest = asked.max()
            assertTrue("the flicks flung the list, not only dragged it: $furthest", furthest > ROWS_DRAGGED)
            SystemClock.sleep(FLING_ENDS_MS)
            touch(fromY = FLICK_HIGH_PX, toY = FLICK_HIGH_PX)
            SystemClock.sleep(FRAMES_MS)
            assertEquals("a tap picks one page", 1, picked.size)
        } finally {
            activity.finish()
        }
    }

    // A quick flick, or a tap when it goes nowhere. The events carry a finger's own times: sending
    // each one takes longer than that here, and a slow last event would end the flick without a fling.
    private fun touch(
        fromY: Float,
        toY: Float,
    ) {
        val down = SystemClock.uptimeMillis()
        val send = { action: Int, step: Int ->
            val y = fromY + (toY - fromY) * step / FLICK_STEPS
            val event = MotionEvent.obtain(down, down + step * STEP_MS, action, TOUCH_X_PX, y, 0)
            instrumentation.sendPointerSync(event)
        }
        send(MotionEvent.ACTION_DOWN, 0)
        for (step in 1..FLICK_STEPS) send(MotionEvent.ACTION_MOVE, step)
        send(MotionEvent.ACTION_UP, FLICK_STEPS)
    }

    private companion object {
        const val FLICKS = 5

        // What the flicks move by without a fling, about two rows each, and the rows in view after.
        const val ROWS_DRAGGED = 2 * FLICKS + 4
        const val FLICK_STEPS = 10
        const val STEP_MS = 8L
        const val FLINGING_MS = 100L
        const val FLING_ENDS_MS = 4_000L
        const val TOUCH_X_PX = 180f
        const val FLICK_LOW_PX = 1_200f
        const val FLICK_HIGH_PX = 300f

        const val WIDTH_DP = 180
        const val HEIGHT_DP = 700

        // Rows are about 240 dp high: three or four show, and the list may prepare the next.
        const val ROWS_NEAR_VIEW = 6
        const val FRAMES_MS = 700L
    }
}
