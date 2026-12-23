package com.rickphobia.ricknotes.panes

import org.junit.Assert.assertEquals
import org.junit.Test

class PaneRowTest {
    @Test
    fun `one Pane gets it all`() = assertEquals(listOf(1_601), paneSizes(listOf(1f), 1_601))

    @Test
    fun `two equal Panes fill an odd length and no more`() =
        assertEquals(listOf(801, 800), paneSizes(listOf(0.5f, 0.5f), 1_601))

    @Test
    fun `the divider's share goes to the first Pane`() =
        assertEquals(listOf(400, 1_200), paneSizes(listOf(0.25f, 0.75f), 1_600))
}
