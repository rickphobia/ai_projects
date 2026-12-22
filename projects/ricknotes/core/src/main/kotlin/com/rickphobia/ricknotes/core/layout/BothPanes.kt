package com.rickphobia.ricknotes.core.layout

/** The place of the Pane at [index]: the same for as long as that Pane is open. */
fun Layout.placeOf(index: Int): Int = (firstPlace + index) % MAX_PANES

/** The index of the Pane at [place] (see [placeOf]), or null when none is open there. */
fun Layout.paneAt(place: Int): Int? = panes.indices.firstOrNull { placeOf(it) == place }

/**
 * The Tab shown in the Pane other than [pane], when Send to can send Both Panes: there are two
 * Panes, their selected Tabs are different Documents, and the other one isn't missing. Otherwise null.
 */
fun Layout.otherPaneDocument(pane: Int): Tab? {
    if (panes.size < MAX_PANES || pane !in panes.indices) return null
    val mine = panes[pane].selectedTab
    val other = panes[(pane + 1) % MAX_PANES].selectedTab
    return other.takeIf { it.path != mine.path && !it.missing }
}
