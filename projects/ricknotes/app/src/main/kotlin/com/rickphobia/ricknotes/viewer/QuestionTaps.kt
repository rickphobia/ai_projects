package com.rickphobia.ricknotes.viewer

import android.content.Context
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.touch.TouchAction
import com.rickphobia.ricknotes.ink.tell
import com.rickphobia.ricknotes.logging.AppLog

/** Undoes or redoes on Question [number] if [action] is the tap for it, as the toolbar's buttons do. */
internal fun OpenPad.tapped(
    number: Int,
    action: TouchAction,
    context: Context,
) {
    when (action) {
        TouchAction.Undo -> {
            val history = history(number)
            if (!history.canUndo) return AppLog.d("two-finger tap with nothing to undo")
            if (!history.undo()) context.tell(R.string.undo_not_possible)
        }

        TouchAction.Redo -> {
            val history = history(number)
            if (history.canRedo) history.redo() else AppLog.d("three-finger tap with nothing to redo")
        }

        else -> {}
    }
}
