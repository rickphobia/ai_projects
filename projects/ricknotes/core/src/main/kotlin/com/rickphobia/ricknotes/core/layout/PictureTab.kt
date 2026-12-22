package com.rickphobia.ricknotes.core.layout

/**
 * The Tab one shared picture goes onto. While it [waits][waiting], that is whichever Tab is in view
 * in the Focused Pane, so closing or switching Tabs before it is placed never strands it. Once
 * placing starts it stays with that Tab, so it is never placed twice.
 */
class PictureTab {
    var waiting = true
        private set

    // Its Pane's place and its Document's path: the same Document can be open in both Panes.
    private var tab: Pair<Int, String>? = null

    /** Call on each change of [layout], before asking [isAt]. */
    fun follow(layout: Layout) {
        if (waiting) tab = layout.selectedTab?.let { layout.placeOf(layout.focused) to it.path }
    }

    fun isAt(
        place: Int,
        path: String,
    ): Boolean = tab == place to path

    /** The picture is being placed, or was refused with a message: it no longer moves. */
    fun settle() {
        waiting = false
    }
}
