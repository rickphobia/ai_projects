package com.rickphobia.ricknotes.ink

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo

/**
 * Whether the volume-up key is held, which makes the pen erase in every Pane until it is let go. It stands in for the
 * pen's side button, whose hold the tablet keeps from apps. A stroke or an erase already begun ends as what it began
 * as.
 *
 * The key is taken only while a Document shows; elsewhere it turns the sound up. Call on the main thread.
 */
internal class HeldEraser {
    var isHeld by mutableStateOf(false)
        private set

    // Documents showing, one per Pane.
    private var showing = 0

    /** The key [keyCode] went down, or repeats while held. True if it was taken. */
    fun keyDown(keyCode: Int): Boolean {
        val taken = keyCode == KeyEvent.KEYCODE_VOLUME_UP && showing > 0
        if (taken) isHeld = true
        return taken
    }

    /** The key [keyCode] was let go. True if its press was taken. */
    fun keyUp(keyCode: Int): Boolean {
        val taken = keyCode == KeyEvent.KEYCODE_VOLUME_UP && isHeld
        if (taken) isHeld = false
        return taken
    }

    /** The key may be let go where the app can't hear it: in a menu, a dialog or another app. */
    fun release() {
        isHeld = false
    }

    fun documentShown() {
        showing++
    }

    fun documentGone() {
        showing--
        if (showing == 0) release()
    }
}

/** The one volume-up key there is. */
internal val heldEraser = HeldEraser()

/** Put it in a Document that shows: the volume-up key erases there, while its window has the focus. */
@Composable
internal fun VolumeKeyErases() {
    val hears = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(hears) { if (!hears) heldEraser.release() }
    DisposableEffect(Unit) {
        heldEraser.documentShown()
        onDispose(heldEraser::documentGone)
    }
}
