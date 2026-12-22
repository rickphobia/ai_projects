@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.panes

import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.KeyCharacterMap
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import com.rickphobia.ricknotes.MainActivity
import com.rickphobia.ricknotes.core.scratch.ScratchSend

// Runs on Android because only a real window decides who gets a key: a text box or the shortcuts.
// Run it on cleared app data: an open Document replaced as it is drawn can crash the emulator's renderer.
class KeyShortcutsOnDeviceTest : InstrumentationTestCase() {
    private lateinit var activity: MainActivity
    private val sent = mutableListOf<Pair<Int, ScratchSend>>()
    private var typed by mutableStateOf("")
    private var focused = false

    override fun setUp() {
        super.setUp()
        activity = launchActivity(instrumentation.targetContext.packageName, MainActivity::class.java, null)
    }

    override fun tearDown() {
        activity.finish()
        super.tearDown()
    }

    /** Two Panes with an open scratch panel each, the second focused, and a text box with focus if [textBox]. */
    private fun show(textBox: Boolean) {
        instrumentation.runOnMainSync {
            activity.setContent {
                if (textBox) {
                    val focus = remember { FocusRequester() }
                    val watched = Modifier.focusRequester(focus).onFocusChanged { focused = it.isFocused }
                    BasicTextField(typed, { typed = it }, watched)
                    LaunchedEffect(focus) { focus.requestFocus() }
                }
            }
        }
        if (textBox) waitUntil { focused }
        instrumentation.runOnMainSync {
            for (pane in 0..1) activity.shortcuts.scratchSends[pane] = { sent += pane to it }
            activity.shortcuts.focusedPane = { 1 }
        }
    }

    private fun waitUntil(done: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + WAIT_MS
        while (!done() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(POLL_MS)
    }

    private fun press(
        keyCode: Int,
        meta: Int = 0,
        repeats: Int = 0,
    ) {
        val down = SystemClock.uptimeMillis()
        for (repeat in 0..repeats) key(down, KeyEvent.ACTION_DOWN, keyCode, repeat, meta)
        key(down, KeyEvent.ACTION_UP, keyCode, 0, meta)
        instrumentation.waitForIdleSync()
    }

    private fun key(
        down: Long,
        action: Int,
        keyCode: Int,
        repeat: Int,
        meta: Int,
    ) = instrumentation.sendKeySync(
        KeyEvent(down, SystemClock.uptimeMillis(), action, keyCode, repeat, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0),
    )

    fun testAHeldKeySendsOnceFromTheFocusedPane() {
        show(textBox = false)
        press(KeyEvent.KEYCODE_2, repeats = 3)
        assertEquals(listOf(1 to ScratchSend.FAIRLY_SURE), sent)
    }

    fun testAKeyWithAModifierSendsNothing() {
        show(textBox = false)
        press(KeyEvent.KEYCODE_2, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
        press(KeyEvent.KEYCODE_2, KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON)
        press(KeyEvent.KEYCODE_2, KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON)
        assertEquals(emptyList<Any>(), sent)
        press(KeyEvent.KEYCODE_5)
        assertEquals("the plain key still sends", listOf(1 to ScratchSend.STUCK), sent)
    }

    fun testATextBoxTakesTheDigit() {
        show(textBox = true)
        press(KeyEvent.KEYCODE_2)
        // The keyboard app may pass the digit on a moment later.
        waitUntil { typed.isNotEmpty() || sent.isNotEmpty() }
        assertEquals("2", typed)
        assertEquals(emptyList<Any>(), sent)
    }

    private companion object {
        const val WAIT_MS = 5_000L
        const val POLL_MS = 50L
    }
}
