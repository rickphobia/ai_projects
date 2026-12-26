package com.rickphobia.ricknotes.toolbar

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo

/** Lenovo's own key code for one press of the pen's side button. Only its `ACTION_UP` comes. */
internal const val PEN_BUTTON_PRESSED = 600

/**
 * The keys that make the pen erase, in every Pane that shows a Document:
 * - The volume-up key, for as long as it is held.
 * - A press of the pen's side button picks the Eraser, and the next one what was picked before. The tablet doesn't tell
 *   apps when that button is let go, so it can't be held.
 *
 * A stroke or an erase already begun ends as what it began as. With no Document showing neither key is taken. Call on
 * the main thread.
 */
internal class EraserKeys {
    /** Whether the volume-up key is held. */
    var isHeld by mutableStateOf(false)
        private set

    private val showing = mutableListOf<PickedKind>()

    /** The key [keyCode] went down, or repeats while held. True if it was taken. */
    fun keyDown(keyCode: Int): Boolean {
        val taken = keyCode == KeyEvent.KEYCODE_VOLUME_UP && showing.isNotEmpty()
        if (taken) isHeld = true
        return taken
    }

    /** The key [keyCode] was let go. True if it was taken. */
    fun keyUp(keyCode: Int): Boolean =
        when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> isHeld.also { release() }
            PEN_BUTTON_PRESSED -> showing.isNotEmpty().also { switch() }
            else -> false
        }

    /** The volume-up key may be let go where the app can't hear it: in a menu, a dialog or another app. */
    fun release() {
        isHeld = false
    }

    // Panes that differ all get the Eraser first, so one press never swaps them round.
    private fun switch() {
        val erase = showing.any { !it.erases }
        showing.forEach { it.erase(erase) }
    }

    fun shown(picked: PickedKind) {
        showing += picked
    }

    fun gone(picked: PickedKind) {
        showing -= picked
        if (showing.isEmpty()) release()
    }
}

/** What is picked in one Document's toolbar, [kind], and what the side button goes back to: the last other pick. */
internal class PickedKind(
    private val kind: MutableState<PenKind>,
) {
    private var before = PenKind.INK

    val erases get() = kind.value == PenKind.ERASER

    /** Call for every pick, whoever made it. */
    fun note() {
        if (!erases) before = kind.value
    }

    fun erase(on: Boolean) {
        if (on == erases) return
        note()
        kind.value = if (on) PenKind.ERASER else before
    }
}

/** The one set of keys there is. */
internal val eraserKeys = EraserKeys()

/** Put it in a Document that shows, with what is picked in its toolbar: the [EraserKeys] work there. */
@Composable
internal fun KeysErase(kind: MutableState<PenKind>) {
    val hears = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(hears) { if (!hears) eraserKeys.release() }
    val picked = remember(kind) { PickedKind(kind) }
    LaunchedEffect(picked, kind.value) { picked.note() }
    DisposableEffect(picked) {
        eraserKeys.shown(picked)
        onDispose { eraserKeys.gone(picked) }
    }
}
