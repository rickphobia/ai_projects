package com.rickphobia.ricknotes.viewer

import androidx.compose.runtime.mutableStateOf

/** What is switched on in one Tab, all off at first; [on] has them in the order of [values]. */
internal class TabSwitches(
    on: List<Boolean> = List(COUNT) { false },
) {
    /** Pinches leave the zoom alone. */
    val zoomLocked = mutableStateOf(on[0])

    /** The Page sidebar is open. */
    val sidebarOpen = mutableStateOf(on[1])

    /** The Page sidebar shows the Outline, if the PDF has one, instead of the page thumbnails. */
    val outlinePicked = mutableStateOf(on[2])

    fun values(): List<Boolean> = listOf(zoomLocked, sidebarOpen, outlinePicked).map { it.value }

    companion object {
        const val COUNT = 3
    }
}
