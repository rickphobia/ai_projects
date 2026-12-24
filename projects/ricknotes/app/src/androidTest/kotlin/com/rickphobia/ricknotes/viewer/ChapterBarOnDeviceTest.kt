package com.rickphobia.ricknotes.viewer

import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.inkfile.InkFileCodec
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.ink.Touch
import com.rickphobia.ricknotes.ink.WindowTouches
import com.rickphobia.ricknotes.ink.pen
import com.rickphobia.ricknotes.ink.pointerAction
import com.rickphobia.ricknotes.panes.PaneScreenTestCase
import java.io.File

// Runs on Android because only a real window lays the bar out and tells a palm from a pen.
class ChapterBarOnDeviceTest : PaneScreenTestCase() {
    private val inkFile get() = File(folder, "$FIRST.ink.json")
    private val chapters get() = checkNotNull(InkSessions.session(File(folder, FIRST))).chapters.map { it.name }

    fun testANotebookWithOneChapterShowsTheBarAndIsNotWrittenTo() {
        makeNotebook()
        val before = inkFile.readText()
        onPanes {
            assertNotNull("the name", find("Chapter 1"))
            assertEquals("the arrows", listOf(false, false), listOf("‹", "›").map { button(it).isEnabled })
            assertNotNull("+ Chapter", find(ADD))
        }
        assertEquals("the Ink file", before, inkFile.readText())
    }

    fun testALecturePdfHasNoBar() =
        onPanes {
            assertNull("the arrow", find("‹"))
            assertNull("+ Chapter", find(ADD))
        }

    fun testAPalmOnTheBarAddsNoChapterWhileThePenWritesAndAFingerDoes() {
        makeNotebook()
        onPanes {
            val window = WindowTouches(instrumentation, activity)
            val place = Rect().also(button(ADD)::getBoundsInScreen)
            val palm = Touch(0, MotionEvent.TOOL_TYPE_FINGER, place.exactCenterX(), place.exactCenterY())
            val nib = pen(place.exactCenterX() / 2, place.bottom + BELOW_BAR_PX)
            window.send(MotionEvent.ACTION_DOWN, nib)
            window.send(pointerAction(MotionEvent.ACTION_POINTER_DOWN, 1), nib, palm)
            window.send(pointerAction(MotionEvent.ACTION_POINTER_UP, 1), nib, palm)
            window.send(MotionEvent.ACTION_UP, nib)
            SystemClock.sleep(SETTLE_MS)
            assertEquals("by a palm", listOf("Chapter 1"), chapters)

            window.send(MotionEvent.ACTION_DOWN, palm)
            window.send(MotionEvent.ACTION_UP, palm)
            SystemClock.sleep(SETTLE_MS)
            assertEquals("by a finger", listOf("Chapter 1", "Chapter 2"), chapters)
        }
    }

    fun testASidewaysSwipeTurnsTheChapterAndThePenDoesNot() {
        makeNotebook()
        onPanes {
            val window = WindowTouches(instrumentation, activity)
            val y = Rect().also(button(ADD)::getBoundsInScreen).bottom + BELOW_BAR_PX

            fun swipe(
                from: Float,
                to: Float,
            ) {
                val finger = Touch(0, MotionEvent.TOOL_TYPE_FINGER, from, y)
                window.send(MotionEvent.ACTION_DOWN, finger)
                window.send(MotionEvent.ACTION_MOVE, finger.copy(x = (from + to) / 2))
                window.send(MotionEvent.ACTION_MOVE, finger.copy(x = to))
                window.send(MotionEvent.ACTION_UP, finger.copy(x = to))
                SystemClock.sleep(SETTLE_MS)
            }
            tapButton(ADD)
            assertNotNull("the new one", find("Chapter 2"))
            swipe(from = 1400f, to = 900f)
            assertNotNull("none after the last", find("Chapter 2"))
            swipe(from = 900f, to = 1400f)
            assertNotNull("back", find("Chapter 1"))
            swipe(from = 900f, to = 1400f)
            assertNotNull("none before the first", find("Chapter 1"))
            swipe(from = 1400f, to = 900f)
            assertNotNull("on again", find("Chapter 2"))

            window.send(MotionEvent.ACTION_DOWN, pen(900f, y))
            window.send(MotionEvent.ACTION_MOVE, pen(1400f, y))
            window.send(MotionEvent.ACTION_UP, pen(1400f, y))
            SystemClock.sleep(SETTLE_MS)
            assertNotNull("by the pen", find("Chapter 2"))
            assertEquals("the pen's line", 1, strokes())
        }
    }

    private fun tapButton(label: String) {
        button(label).performAction(AccessibilityNodeInfo.ACTION_CLICK)
        SystemClock.sleep(SETTLE_MS)
    }

    private fun strokes() = checkNotNull(InkSessions.session(File(folder, FIRST))).snapshot().strokes.size

    private fun makeNotebook() =
        inkFile.writeText(InkFileCodec.encode(InkFile.empty(1).copy(notebook = PageBackground.LINED)))

    private companion object {
        const val ADD = "+ Chapter"
        const val BELOW_BAR_PX = 400f
    }
}
