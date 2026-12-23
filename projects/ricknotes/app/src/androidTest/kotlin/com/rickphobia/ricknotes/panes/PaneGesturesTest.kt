package com.rickphobia.ricknotes.panes

import android.os.SystemClock
import android.view.MotionEvent
import com.rickphobia.ricknotes.core.layout.EQUAL_PANES
import com.rickphobia.ricknotes.core.layout.Layout
import com.rickphobia.ricknotes.core.layout.TabPosition
import com.rickphobia.ricknotes.core.touch.FingerGestures
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.ink.Touch
import com.rickphobia.ricknotes.ink.WindowTouches
import com.rickphobia.ricknotes.ink.pen
import com.rickphobia.ricknotes.ink.pointerAction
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
            assertTrue("undo", session.canUndo)
            change { close(0, 0) }
            assertFalse("a session left behind", InkSessions.isOpen(pdf))
        }

    fun testATabMovedAndClosedBeforeItsDocumentOpensLeavesNoSession() =
        onPanes({ firstBesideSecond() }) {
            val pdf = File(folder, FIRST)
            checkNotNull(InkSessions.session(pdf)).addStroke(testStroke)
            val window = WindowTouches(instrumentation, activity)
            val tab = finger(FIRST_TAB_X_DP * display.density, TAB_BAR_Y_DP * display.density)
            val there = finger(width * 0.75f, height / 2)
            window.send(MotionEvent.ACTION_DOWN, tab)
            SystemClock.sleep(LONG_PRESS_MS)
            for (step in 1..DRAG_STEPS) {
                val x = tab.x + (there.x - tab.x) * step / DRAG_STEPS
                window.send(MotionEvent.ACTION_MOVE, finger(x, tab.y + (there.y - tab.y) * step / DRAG_STEPS))
            }
            window.send(MotionEvent.ACTION_UP, there) {
                val tabs = layout.layout.panes.flatMap { it.tabs }
                assertEquals("moved", listOf(SECOND, FIRST), tabs.map { it.path })
                layout.change { close(0, 1) }
            }
            SystemClock.sleep(SETTLE_MS)

            assertFalse("a session left behind", InkSessions.isOpen(pdf))
            assertTrue("the ink is saved", File(folder, "$FIRST.ink.json").readText().contains(testStroke.id.value))
        }

    fun testAPalmOnTheDividerDoesNotDragItWhileThePenWrites() =
        onPanes({ open(FIRST, TOP).split().open(SECOND, TOP) }) {
            val window = WindowTouches(instrumentation, activity)
            val nib = pen(width / 4, height / 2)
            val palm = finger(width / 2, height / 2)
            window.send(MotionEvent.ACTION_DOWN, nib)
            window.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, 1), nib, palm)
            repeat(DRAG_STEPS) { window.send(MotionEvent.ACTION_MOVE, nib, palm.copy(x = palm.x - it * PALM_STEP_PX)) }
            window.send(pointerAction(MotionEvent.ACTION_POINTER_UP, 1), nib, palm)
            window.send(MotionEvent.ACTION_UP, nib)
            SystemClock.sleep(SETTLE_MS)
            assertEquals("by a palm", EQUAL_PANES, layout.layout.divider)

            drag(width / 2, height / 2, width * 0.4f, height / 2)
            assertEquals("by a finger", 0.4f, layout.layout.divider, DRAG_SLOP)
        }

    fun testATwoFingerTapUndoesOnce() {
        gestures = FingerGestures(twoFingerTapUndo = true)
        onPanes {
            val session = checkNotNull(InkSessions.session(File(folder, FIRST)))
            instrumentation.runOnMainSync { session.addStroke(testStroke) }
            assertTrue("before", session.canUndo)
            val window = WindowTouches(instrumentation, activity)
            val one = finger(width / 2, height / 2)
            val two = one.copy(id = 1, x = one.x + 200)
            window.send(MotionEvent.ACTION_DOWN, one)
            window.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, 1), one, two)
            window.send(pointerAction(MotionEvent.ACTION_POINTER_UP, 1), one, two)
            window.send(MotionEvent.ACTION_UP, one)
            SystemClock.sleep(SETTLE_MS)

            assertFalse("undo", session.canUndo)
            assertTrue("redo", session.canRedo)
        }
    }

    fun testAnInkFileAndroidRefusesToReadOpensReadOnlyAndIsLeftAlone() {
        val ink = File(folder, "$FIRST.ink.json").apply { writeText("{}") }
        assertTrue(ink.setReadable(false, false))
        onPanes {
            assertTrue("read-only", checkNotNull(InkSessions.session(File(folder, FIRST))).readOnly)
        }
        assertTrue(ink.setReadable(true))
        assertEquals("{}", ink.readText())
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

    private fun Layout.firstBesideSecond() =
        open(FIRST, TOP)
            .split()
            .open(SECOND, TOP)
            .close(1, 0)
            .focus(0)

    private fun finger(
        x: Float,
        y: Float,
    ) = Touch(0, MotionEvent.TOOL_TYPE_FINGER, x, y)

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
        const val PALM_STEP_PX = 20f

        // The finger moves this far, as a share of the width, before the drag starts.
        const val DRAG_SLOP = 0.02f
    }
}
