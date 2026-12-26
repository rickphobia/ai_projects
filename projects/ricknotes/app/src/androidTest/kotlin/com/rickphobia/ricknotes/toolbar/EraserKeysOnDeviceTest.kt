@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.toolbar

import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.viewinterop.AndroidView
import com.rickphobia.ricknotes.MainActivity
import com.rickphobia.ricknotes.diagnostics.PenEvent
import com.rickphobia.ricknotes.diagnostics.PenEventView

// Runs on Android because only a real window decides who gets a key: Compose or the Activity.
class EraserKeysOnDeviceTest : InstrumentationTestCase() {
    private lateinit var activity: MainActivity
    private val kind = mutableStateOf(PenKind.INK)
    private var focused = false

    override fun setUp() {
        super.setUp()
        activity = launchActivity(instrumentation.targetContext.packageName, MainActivity::class.java, null)
    }

    override fun tearDown() {
        activity.finish()
        super.tearDown()
    }

    fun testThePensButtonPicksTheEraserAndGoesBack() {
        show { KeysErase(kind) }
        penButton()
        assertEquals(PenKind.ERASER, kind.value)
        penButton()
        assertEquals(PenKind.INK, kind.value)
    }

    fun testThePensButtonWorksWithATextBoxInFocus() {
        show {
            KeysErase(kind)
            val focus = remember { FocusRequester() }
            BasicTextField("", {}, Modifier.focusRequester(focus).onFocusChanged { focused = it.isFocused })
            LaunchedEffect(focus) { focus.requestFocus() }
        }
        waitUntil { focused }
        assertTrue("the text box has the focus", focused)
        penButton()
        assertEquals(PenKind.ERASER, kind.value)
    }

    fun testVolumeUpErasesWhileItIsHeld() {
        show { KeysErase(kind) }
        send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP)
        assertTrue(eraserKeys.isHeld)
        send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_VOLUME_UP)
        assertFalse(eraserKeys.isHeld)
        assertEquals(PenKind.INK, kind.value)
    }

    fun testThePenTestScreenShowsEachKeyOnce() {
        val seen = mutableListOf<PenEvent>()
        lateinit var screen: PenEventView
        show { AndroidView({ PenEventView(it) { event -> seen += event }.also { made -> screen = made } }) }
        waitUntil { screen.isFocused }
        assertTrue("the pen test screen has the focus", screen.isFocused)
        penButton()
        send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A)
        send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_A)
        assertEquals(listOf("ACTION_UP", "ACTION_DOWN", "ACTION_UP"), seen.map { it.action })
    }

    private fun show(content: @Composable () -> Unit) {
        var shown = false
        instrumentation.runOnMainSync {
            activity.setContent {
                content()
                // Runs once the content is there, after its own effects.
                LaunchedEffect(Unit) { shown = true }
            }
        }
        waitUntil { shown && activity.hasWindowFocus() }
        assertTrue("the content shows", shown)
        instrumentation.waitForIdleSync()
    }

    /** One press, as the tablet sends it: let go, without ever going down. */
    private fun penButton() = send(KeyEvent.ACTION_UP, PEN_BUTTON_PRESSED)

    private fun send(
        action: Int,
        keyCode: Int,
    ) {
        instrumentation.runOnMainSync { activity.window.decorView.dispatchKeyEvent(KeyEvent(action, keyCode)) }
        instrumentation.waitForIdleSync()
    }

    private fun waitUntil(done: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + WAIT_MS
        while (!done() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(POLL_MS)
    }

    private companion object {
        const val WAIT_MS = 5_000L
        const val POLL_MS = 50L
    }
}
