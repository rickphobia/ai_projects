package com.rickphobia.ricknotes.panes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.layout.EQUAL_PANES
import com.rickphobia.ricknotes.core.layout.MIN_PANE_SHARE
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore

// Room for a Question's number, its buttons and handwriting that can still be read.
private const val MIN_SIDE_DP = 240f

/**
 * How much of the width the left one of two sides gets: half until the student drags the bar between
 * them, then what they left, kept in [settings] under [name].
 */
internal class SideShare<S>(
    name: String,
    private val settings: S,
) where S : SettingsSource, S : SettingsStore {
    private val key = "side_share_$name"
    private var left by mutableFloatStateOf(
        settings.read(key)?.toFloatOrNull()?.takeIf { it in 0f..1f } ?: EQUAL_PANES,
    )

    // Where the finger is, which may be past a limit the bar stopped at.
    private var finger: Float? = null

    /** The left side's share on a screen [widthDp] wide. A narrow one may show less than was picked. */
    fun on(widthDp: Float): Float = left.within(widthDp)

    /** The finger moved right by [by], a share of the width. */
    fun drag(
        by: Float,
        widthDp: Float,
    ) {
        val at = (finger ?: on(widthDp)) + by
        finger = at
        left = at.within(widthDp)
    }

    fun dragEnded() {
        finger = null
        settings.write(key, left.toString())
    }

    fun makeEqual() {
        left = EQUAL_PANES
        dragEnded()
    }
}

private fun Float.within(widthDp: Float): Float {
    val least = (MIN_SIDE_DP / widthDp).coerceIn(MIN_PANE_SHARE, EQUAL_PANES)
    return coerceIn(least, 1 - least)
}
