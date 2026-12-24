package com.rickphobia.ricknotes.panes

import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.rickphobia.ricknotes.core.session.DocumentSession
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.ink.Touch
import com.rickphobia.ricknotes.ink.WindowTouches
import com.rickphobia.ricknotes.ink.pen
import com.rickphobia.ricknotes.ink.pointerAction
import java.io.File

// The hand that writes, resting on the rows of buttons above a page. Runs on Android because only a real
// window tells a palm from a pen.
class PalmOnToolbarTest : PaneScreenTestCase() {
    private val width get() =
        instrumentation.targetContext.resources.displayMetrics.widthPixels
            .toFloat()
    private val selected get() =
        layout.layout.panes
            .first()
            .selectedTab.path
    private val window by lazy { WindowTouches(instrumentation, activity) }

    fun testAPalmOnUndoRightAfterAStrokeKeepsItAndAFingerLaterUndoesIt() =
        onPanes {
            val session = sessionOf(FIRST)
            val undo = placeOf("Undo")
            write(width / 2)
            tap(undo)
            settle()
            assertTrue("the stroke, after a palm", session.canUndo)

            tap(undo)
            settle()
            assertFalse("the stroke, after a finger", session.canUndo)
        }

    fun testThePenItselfUndoesRightAfterItsStroke() =
        onPanes {
            val session = sessionOf(FIRST)
            val undo = placeOf("Undo")
            write(width / 2)
            window.send(MotionEvent.ACTION_DOWN, pen(undo.exactCenterX(), undo.exactCenterY()))
            window.send(MotionEvent.ACTION_UP, pen(undo.exactCenterX(), undo.exactCenterY()))
            settle()
            assertFalse("the stroke", session.canUndo)
            assertTrue("undone, not never written", session.canRedo)
        }

    fun testAPalmOnUndoWhileThePenWritesKeepsTheStrokeBefore() =
        onPanes {
            val session = sessionOf(FIRST)
            write(width / 2)
            settle()
            val palm = finger(placeOf("Undo"))
            val nib = pen(width / 2, WRITING_Y + LINE_PX)
            window.send(MotionEvent.ACTION_DOWN, nib)
            window.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, 1), nib, palm)
            window.send(pointerAction(MotionEvent.ACTION_POINTER_UP, 1), nib, palm)
            window.send(MotionEvent.ACTION_MOVE, nib.copy(x = nib.x + LINE_PX))
            window.send(MotionEvent.ACTION_UP, nib.copy(x = nib.x + LINE_PX))
            settle()
            assertFalse("nothing was undone", session.canRedo)
            assertEquals("strokes", 2, session.strokes.size)
        }

    fun testAPalmOnTheOtherPanesToolbarPressesNothing() =
        onPanes({ open(FIRST, TOP).split().open(SECOND, TOP) }) {
            // Undo is scrolled out of sight in half a screen.
            val split = findAll("Open in the other Pane").map(::placeOf).maxBy { it.left }
            val firstPane = {
                layout.layout.panes
                    .first()
                    .tabs
                    .map { it.path }
            }
            write(width / 4)
            tap(split)
            settle()
            assertEquals("after a palm", listOf(FIRST), firstPane())

            tap(split)
            settle()
            assertEquals("after a finger", listOf(FIRST, SECOND), firstPane())
        }

    fun testAPalmOnTheTabBarLeavesTheTabAndAFingerLaterSwitchesIt() =
        onPanes({ open(SECOND, TOP).open(FIRST, TOP) }) {
            val tab = placeOf(SECOND)
            write(width / 2)
            tap(tab)
            settle()
            assertEquals("after a palm", FIRST, selected)

            tap(tab)
            settle()
            assertEquals("after a finger", SECOND, selected)
        }

    private fun sessionOf(name: String): DocumentSession =
        checkNotNull(InkSessions.session(File(folder, name))) { "no session of $name" }

    private fun write(x: Float) {
        window.send(MotionEvent.ACTION_DOWN, pen(x, WRITING_Y))
        repeat(MOVES) { window.send(MotionEvent.ACTION_MOVE, pen(x + LINE_PX * (it + 1) / MOVES, WRITING_Y)) }
        window.send(MotionEvent.ACTION_UP, pen(x + LINE_PX, WRITING_Y))
    }

    private fun tap(at: Rect) {
        window.send(MotionEvent.ACTION_DOWN, finger(at))
        window.send(MotionEvent.ACTION_UP, finger(at))
    }

    private fun finger(at: Rect) = Touch(0, MotionEvent.TOOL_TYPE_FINGER, at.exactCenterX(), at.exactCenterY())

    private fun placeOf(label: String) = placeOf(button(label))

    private fun placeOf(node: AccessibilityNodeInfo) = Rect().also(clickable(node)::getBoundsInScreen)

    private fun settle() = SystemClock.sleep(SETTLE_MS)

    private companion object {
        const val WRITING_Y = 900f
        const val LINE_PX = 120f
        const val MOVES = 6
    }
}
