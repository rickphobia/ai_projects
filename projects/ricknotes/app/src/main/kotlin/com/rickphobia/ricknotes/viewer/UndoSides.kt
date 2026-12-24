package com.rickphobia.ricknotes.viewer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import com.rickphobia.ricknotes.core.scratch.WritingSide
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/** One side's undo history as it is now. [undo] is false, changing nothing, when the last step can't be taken back. */
internal class UndoHistory(
    val canUndo: Boolean,
    val canRedo: Boolean,
    val undo: () -> Boolean,
    val redo: () -> Unit,
)

/** Which side of one Tab the toolbar's Undo and Redo act on: the one used last. [onUse] hears of each use. */
internal class UndoSides(
    private val onUse: () -> Unit = {},
) {
    private var last by mutableStateOf(WritingSide.PAGE)

    fun used(side: WritingSide) {
        last = side
        onUse()
    }

    /** The history of the side used last, or of the first one [showing] when that side isn't. */
    fun history(showing: Map<WritingSide, UndoHistory>): UndoHistory =
        showing[last] ?: showing.values.firstOrNull() ?: nothing

    private companion object {
        // The scratch pad shows alone and is still opening.
        val nothing = UndoHistory(canUndo = false, canRedo = false, undo = { false }, redo = {})
    }
}

/**
 * Goes round [side] and only watches, for [sides]. The pen coming down there uses it, and so does a finger
 * that changes its ink, with Finger erase or the Lasso menu: [revision] moves on with each change.
 */
internal fun Modifier.noteUse(
    sides: UndoSides,
    side: WritingSide,
    revision: () -> Int,
): Modifier =
    pointerInput(sides, side) {
        coroutineScope {
            awaitPointerEventScope {
                var before = revision()
                var touching = false
                while (true) {
                    val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                    if (changes.any { it.isPen() && it.changedToDownIgnoreConsumed() }) sides.used(side)
                    if (!touching) before = revision()
                    touching = changes.any { it.pressed }
                    val atStart = before
                    // Later, as the side itself hears of the lift only after this.
                    if (!touching) {
                        launch {
                            yield()
                            if (revision() != atStart) sides.used(side)
                        }
                    }
                }
            }
        }
    }
