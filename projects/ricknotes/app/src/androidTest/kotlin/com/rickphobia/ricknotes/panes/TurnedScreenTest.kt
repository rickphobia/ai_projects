package com.rickphobia.ricknotes.panes

import android.app.UiAutomation
import android.content.res.Configuration
import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.rickphobia.ricknotes.core.session.DocumentSession
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.ink.Touch
import com.rickphobia.ricknotes.ink.WindowTouches
import com.rickphobia.ricknotes.ink.pen
import com.rickphobia.ricknotes.shell
import java.io.File

/**
 * Turning the tablet, or changing how Android shows the app, keeps the undo history. Runs on Android because the
 * manifest decides whether the screen is restarted, and Compose which Tabs stay when the Panes are laid out anew.
 * Starts wider than tall, as the emulator's tablet is made.
 */
class TurnedScreenTest : PaneScreenTestCase() {
    private val automation get() = instrumentation.uiAutomation

    override fun setUp() {
        super.setUp()
        automation.setRotation(UiAutomation.ROTATION_FREEZE_0)
        SystemClock.sleep(SETTLE_MS)
    }

    override fun tearDown() {
        automation.shell("cmd uimode night no")
        automation.shell("settings put system font_scale 1.0")
        automation.shell("wm density reset")
        automation.setRotation(UiAutomation.ROTATION_FREEZE_0)
        super.tearDown()
    }

    fun testAPageKeepsUndoAndRedo() =
        onPanes {
            val session = session(FIRST)
            writeAt(PAGE_X)
            assertEquals("written", 1, session.strokes.size)

            turn(UiAutomation.ROTATION_FREEZE_90)
            assertSame("the session", session, session(FIRST))
            tap(UNDO)
            assertEquals("after Undo", 0, session.strokes.size)

            turn(UiAutomation.ROTATION_FREEZE_0)
            tap(REDO)
            assertEquals("after Redo", 1, session.strokes.size)
        }

    fun testAQuestionKeepsUndoAndRedo() =
        onPanes {
            tap(SCRATCH_PAD)
            writeAt(RIGHT_X)
            assertEquals("the page is untouched", 0, session(FIRST).strokes.size)
            assertTrue("written", toolbarButton(UNDO).isEnabled)

            turn(UiAutomation.ROTATION_FREEZE_90)
            assertTrue("Undo after turning", toolbarButton(UNDO).isEnabled)
            tap(UNDO)
            assertFalse("nothing left to undo", toolbarButton(UNDO).isEnabled)

            turn(UiAutomation.ROTATION_FREEZE_0)
            tap(REDO)
            assertTrue("the stroke is back", toolbarButton(UNDO).isEnabled)
        }

    fun testBothPanesOfASplitKeepTheirs() =
        onPanes({ open(FIRST, TOP).split().open(SECOND, TOP) }) {
            val sessions = listOf(session(FIRST), session(SECOND))
            writeAt(PAGE_X)
            writeAt(RIGHT_X)
            assertEquals("written", listOf(1, 1), sessions.map { it.strokes.size })

            turn(UiAutomation.ROTATION_FREEZE_90)
            assertEquals("the sessions", sessions, listOf(session(FIRST), session(SECOND)))
            tap(UNDO, pane = 0)
            tap(UNDO, pane = 1)
            assertEquals("after Undo", listOf(0, 0), sessions.map { it.strokes.size })
        }

    fun testDarkModeAndLargerTextKeepTheSession() =
        onPanes {
            val session = session(FIRST)
            session.addStroke(testStroke)
            automation.shell("cmd uimode night yes")
            automation.shell("settings put system font_scale 1.3")
            SystemClock.sleep(SETTLE_MS)

            val shown = activity.resources.configuration
            assertEquals("dark", Configuration.UI_MODE_NIGHT_YES, shown.uiMode and Configuration.UI_MODE_NIGHT_MASK)
            assertEquals("larger text", 1.3f, shown.fontScale)
            assertSame("the session", session, session(FIRST))
            assertTrue("undo", session.canUndo)
        }

    fun testALargerDisplaySizeKeepsUndo() =
        onPanes {
            val session = session(FIRST)
            writeAt(PAGE_X)
            val before = activity.resources.configuration.densityDpi
            automation.shell("wm density ${before * 5 / 4}")
            SystemClock.sleep(SETTLE_MS)

            assertEquals("larger", before * 5 / 4, activity.resources.configuration.densityDpi)
            assertSame("the session", session, session(FIRST))
            tap(UNDO)
            assertEquals("after Undo", 0, session.strokes.size)
        }

    private fun turn(rotation: Int) {
        assertTrue("turned", automation.setRotation(rotation))
        SystemClock.sleep(SETTLE_MS)
    }

    private fun writeAt(x: Float) {
        val touches = WindowTouches(instrumentation, activity)
        touches.send(MotionEvent.ACTION_DOWN, pen(x, WRITTEN_Y))
        for (step in 1..WRITTEN_STEPS) touches.send(MotionEvent.ACTION_MOVE, pen(x + step * STEP_PX, WRITTEN_Y))
        touches.send(MotionEvent.ACTION_UP, pen(x + WRITTEN_STEPS * STEP_PX, WRITTEN_Y))
        SystemClock.sleep(SETTLE_MS)
    }

    private fun tap(
        name: String,
        pane: Int = 0,
    ) {
        assertTrue("tapped $name", toolbarButton(name, pane).performAction(AccessibilityNodeInfo.ACTION_CLICK))
        SystemClock.sleep(SETTLE_MS)
    }

    // Not named button: a call without a Pane would go to the one of PaneScreenTestCase, which doesn't swipe.
    private fun toolbarButton(
        name: String,
        pane: Int = 0,
    ): AccessibilityNodeInfo {
        fun named(name: String) = nodes().filter { it.isClickable && it.says(name) }
        // On an upright screen the toolbar is wider than the Pane.
        if (named(name).size <= pane) named(FIRST_IN_TOOLBAR).forEach(::swipeToolbarFrom)
        return checkNotNull(named(name).getOrNull(pane)) { "no $name in Pane $pane" }
    }

    private fun swipeToolbarFrom(first: AccessibilityNodeInfo) {
        val at = Rect().also(first::getBoundsInScreen)
        val touches = WindowTouches(instrumentation, activity)
        val from = activity.window.decorView.width * 0.9f

        fun finger(step: Int) =
            Touch(0, MotionEvent.TOOL_TYPE_FINGER, from * (1 - step.toFloat() / SWIPE_STEPS), at.exactCenterY())
        touches.send(MotionEvent.ACTION_DOWN, finger(0))
        for (step in 1..SWIPE_STEPS) touches.send(MotionEvent.ACTION_MOVE, finger(step))
        touches.send(MotionEvent.ACTION_UP, finger(SWIPE_STEPS))
        SystemClock.sleep(SETTLE_MS)
    }

    private fun nodes(): List<AccessibilityNodeInfo> {
        // Else it still has the toolbar as it was before a swipe.
        automation.clearCache()
        return automation.rootInActiveWindow?.withChildren().orEmpty()
    }

    private fun AccessibilityNodeInfo.withChildren(): List<AccessibilityNodeInfo> =
        listOf(this) + (0 until childCount).flatMap { getChild(it)?.withChildren().orEmpty() }

    // Compose gives a text button's words to a child of what is tapped.
    private fun AccessibilityNodeInfo.says(name: String): Boolean =
        contentDescription?.toString() == name ||
            text?.toString() == name ||
            (0 until childCount).any { getChild(it)?.says(name) == true }

    private fun session(document: String): DocumentSession =
        checkNotNull(InkSessions.session(File(folder, document))) { "$document is not open" }

    private companion object {
        const val UNDO = "Undo"
        const val REDO = "Redo"
        const val SCRATCH_PAD = "Scratch pad"
        const val FIRST_IN_TOOLBAR = "Back"
        const val SWIPE_STEPS = 12

        // On the left and the right half of a screen wider than tall.
        const val PAGE_X = 400f
        const val RIGHT_X = 1_700f
        const val WRITTEN_Y = 900f
        const val WRITTEN_STEPS = 10
        const val STEP_PX = 20f
    }
}
