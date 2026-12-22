package com.rickphobia.ricknotes.panes

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.rickphobia.ricknotes.core.layout.placeOf
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.viewer.ScratchSends

/**
 * The keyboard shortcuts of the Document screen. `MainActivity` hands them the keys no view took,
 * which is every one while the page list shows, since it never takes focus. A text box takes the
 * digits typed in it, so those never get here.
 */
class KeyShortcuts {
    /** What Ctrl+W does, set while a screen with Tabs shows. */
    var closeTab: (() -> Unit)? = null

    /** What Ctrl+\ does, set while a screen with Tabs shows. */
    var split: (() -> Unit)? = null

    /** The number keys send for the scratch panel showing in the Pane at this place, if it has one. */
    var focusedPane: () -> Int = { 0 }

    internal val scratchSends: ScratchSends = mutableMapOf()

    /** True when [event] was a Ctrl shortcut, run once per press however long the key is held. */
    fun handle(event: KeyEvent): Boolean {
        val action = if (event.isCtrlPressed) actionFor(event.keyCode) else null
        if (action != null && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) action()
        return action != null
    }

    /** True when the key pressed in [event] sent a Question. */
    fun keyDown(event: KeyEvent): Boolean {
        val choice = if (event.hasNoModifiers()) scratchKey(event.keyCode, event.repeatCount) else null
        val send = scratchSends[focusedPane()]
        if (choice == null || send == null) return false
        send(choice)
        return true
    }

    private fun actionFor(keyCode: Int): (() -> Unit)? =
        when (keyCode) {
            KeyEvent.KEYCODE_W -> closeTab
            KeyEvent.KEYCODE_BACKSLASH -> split
            else -> null
        }
}

/** What a key with no modifier sends, on its first press only. */
internal fun scratchKey(
    keyCode: Int,
    repeatCount: Int,
): ScratchSend? {
    if (repeatCount != 0) return null
    return when (keyCode) {
        KeyEvent.KEYCODE_1 -> ScratchSend.SURE
        KeyEvent.KEYCODE_2 -> ScratchSend.FAIRLY_SURE
        KeyEvent.KEYCODE_3 -> ScratchSend.UNSURE
        KeyEvent.KEYCODE_4 -> ScratchSend.GUESS
        KeyEvent.KEYCODE_5 -> ScratchSend.STUCK
        else -> null
    }
}

/**
 * While this screen shows, Ctrl+W closes the Focused Pane's selected Tab, Ctrl+\ splits it and the
 * number keys send from its scratch panel.
 */
@Composable
internal fun PaneShortcuts(context: PaneContext) {
    DisposableEffect(context.shortcuts) {
        val layout = context.layout
        context.shortcuts.closeTab = {
            layout.change { panes.getOrNull(focused)?.let { close(focused, it.selected) } ?: this }
        }
        context.shortcuts.split = { layout.change { split() } }
        context.shortcuts.focusedPane = { layout.layout.run { placeOf(focused) } }
        onDispose {
            context.shortcuts.closeTab = null
            context.shortcuts.split = null
        }
    }
}
