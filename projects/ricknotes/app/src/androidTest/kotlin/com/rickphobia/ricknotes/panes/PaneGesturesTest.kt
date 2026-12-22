package com.rickphobia.ricknotes.panes

import android.os.SystemClock
import android.view.MotionEvent
import com.rickphobia.ricknotes.core.layout.TabPosition
import com.rickphobia.ricknotes.ink.InkSessions
import java.io.File

// Drags Tabs and pages with a finger, on a screen wider than tall, so the Panes are side by side.
class PaneGesturesTest : PaneScreenTestCase() {
    private val display get() = instrumentation.targetContext.resources.displayMetrics
    private val width get() = display.widthPixels.toFloat()
    private val height get() = display.heightPixels.toFloat()
    private val position get() = checkNotNull(layout.layout.selectedTab).position

    fun testATabDraggedOntoItsDocumentNotYetOpenedThereKeepsItsUndo() =
        onPanes({ open(FIRST, TOP).split().open(SECOND, TOP).focus(0) }) {
            val pdf = File(folder, FIRST)
            val session = checkNotNull(InkSessions.session(pdf))
            session.addStroke(testStroke)
            session.saveNow()

            dragFirstTabToTheRight()

            assertEquals("Panes left", 1, layout.layout.panes.size)
            assertSame("the session", session, InkSessions.session(pdf))
            change { close(0, 0) }
            assertFalse("a session left behind", InkSessions.isOpen(pdf))
        }

    fun testATabDraggedOntoItsDocumentBringsItsPageAndZoom() =
        onPanes({ open(LONG, TabPosition(5, 2f)).split().moved(1, 0, TabPosition(1, 1f)).focus(0) }) {
            dragFirstTabToTheRight()
            // Moving the pages a little makes the viewer save where it really is.
            drag(width / 2, height * 0.6f, width / 2, height * 0.6f - NUDGE_PX)

            assertEquals(TabPosition(5, 2f), position)
        }

    fun testThePageInViewStaysWhenThePaneGrows() =
        onPanes({ open(FIRST, TOP).split().open(LONG, TabPosition(3, 1f)) }) {
            // Shows the end of the page before in the top quarter of the Pane.
            drag(width * 0.75f, height * 0.5f, width * 0.75f, height * 0.75f)
            assertEquals("before", 3, position.pageIndex)

            change { close(0, 0) }

            assertEquals("after", 3, position.pageIndex)
        }

    private fun dragFirstTabToTheRight() {
        val density = display.density
        drag(FIRST_TAB_X_DP * density, TAB_BAR_Y_DP * density, width * 0.75f, height / 2, holdMs = LONG_PRESS_MS)
    }

    // Presses for [holdMs], moves there slowly and rests before letting go, so nothing flings.
    private fun drag(
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        holdMs: Long = 0,
    ) {
        val down = SystemClock.uptimeMillis()

        fun send(
            action: Int,
            share: Float,
        ) {
            val x = fromX + (toX - fromX) * share
            val y = fromY + (toY - fromY) * share
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            instrumentation.sendPointerSync(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, 0f)
        SystemClock.sleep(holdMs)
        for (step in 1..DRAG_STEPS) {
            send(MotionEvent.ACTION_MOVE, step.toFloat() / DRAG_STEPS)
            SystemClock.sleep(STEP_MS)
        }
        SystemClock.sleep(REST_MS)
        send(MotionEvent.ACTION_MOVE, 1f)
        send(MotionEvent.ACTION_UP, 1f)
        SystemClock.sleep(SETTLE_MS)
    }

    private companion object {
        const val FIRST_TAB_X_DP = 36f
        const val TAB_BAR_Y_DP = 28f
        const val NUDGE_PX = 60f
        const val LONG_PRESS_MS = 900L
        const val DRAG_STEPS = 20
        const val STEP_MS = 16L
        const val REST_MS = 200L
    }
}
