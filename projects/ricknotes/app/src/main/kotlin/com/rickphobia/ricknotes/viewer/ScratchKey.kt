package com.rickphobia.ricknotes.viewer

import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.rickphobia.ricknotes.core.scratch.ScratchSend

internal fun scratchKey(
    keyCode: Int,
    panelOpen: Boolean,
    textFocused: Boolean,
    repeatCount: Int,
): ScratchSend? {
    if (!panelOpen || textFocused || repeatCount != 0) return null
    return when (keyCode) {
        KeyEvent.KEYCODE_1 -> ScratchSend.SURE
        KeyEvent.KEYCODE_2 -> ScratchSend.FAIRLY_SURE
        KeyEvent.KEYCODE_3 -> ScratchSend.UNSURE
        KeyEvent.KEYCODE_4 -> ScratchSend.GUESS
        KeyEvent.KEYCODE_5 -> ScratchSend.STUCK
        else -> null
    }
}

// The ink views don't take keyboard focus. Give it to the visible Document when its
// panel opens or the student returns to it in split view. Child editors get keys first.
@Composable
internal fun Modifier.scratchKeys(
    panelOpen: Boolean,
    send: (ScratchSend) -> Unit,
): Modifier {
    if (!panelOpen) return this
    val focus = remember { FocusRequester() }
    val keyboard = LocalContext.current.getSystemService(InputMethodManager::class.java)
    LaunchedEffect(focus) { focus.requestFocus() }
    return this
        .pointerInput(focus) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                focus.requestFocus()
            }
        }.onKeyEvent { key ->
            val event = key.nativeKeyEvent
            if (event.action != KeyEvent.ACTION_DOWN || !event.hasNoModifiers()) return@onKeyEvent false
            val choice = scratchKey(event.keyCode, panelOpen, keyboard?.isAcceptingText == true, event.repeatCount)
            if (choice != null) send(choice)
            choice != null
        }.focusRequester(focus)
        .focusTarget()
}
