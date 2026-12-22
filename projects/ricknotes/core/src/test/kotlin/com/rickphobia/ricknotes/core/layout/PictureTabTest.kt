package com.rickphobia.ricknotes.core.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureTabTest {
    private val top = TabPosition(pageIndex = 0, zoom = 1f)
    private val twoTabs = Layout().open("a.pdf", top).open("b.pdf", top)
    private val picture = PictureTab()

    @Test
    fun `it goes to the Tab in view in the Focused Pane`() {
        val split = twoTabs.split().open("c.pdf", top)

        assertEquals(listOf(1 to "c.pdf"), tabsGiven(split))
        assertEquals(listOf(0 to "b.pdf"), tabsGiven(split.focus(0)))
    }

    @Test
    fun `the same Document in both Panes gets it once`() {
        assertEquals(listOf(1 to "b.pdf"), tabsGiven(twoTabs.split()))
    }

    @Test
    fun `while it waits it follows a switch and a closed Tab`() {
        assertEquals(listOf(0 to "b.pdf"), tabsGiven(twoTabs))
        assertEquals(listOf(0 to "a.pdf"), tabsGiven(twoTabs.select(0, 0)))
        assertEquals(listOf(0 to "b.pdf"), tabsGiven(twoTabs.close(0, 0)))
        assertTrue(picture.waiting)
    }

    @Test
    fun `once placing starts it stays with its Tab`() {
        tabsGiven(twoTabs)
        picture.settle()

        assertFalse(picture.waiting)
        assertEquals(listOf(0 to "b.pdf"), tabsGiven(twoTabs.select(0, 0)))
        assertEquals(emptyList<Pair<Int, String>>(), tabsGiven(twoTabs.close(0, 1)))
    }

    @Test
    fun `once placing starts it stays with its Tab when the Pane before it closes`() {
        val split = twoTabs.split()
        picture.follow(split)
        picture.settle()

        val left = split.close(0, 0).close(0, 0)
        assertTrue(picture.isAt(left.placeOf(0), "b.pdf"))
    }

    @Test
    fun `with no Tab open it waits`() {
        assertEquals(emptyList<Pair<Int, String>>(), tabsGiven(Layout()))
        assertTrue(picture.waiting)
    }

    // The Tabs of [layout] that are handed the picture, as Pane and path.
    private fun tabsGiven(layout: Layout): List<Pair<Int, String>> {
        picture.follow(layout)
        return layout.panes
            .flatMapIndexed { index, pane -> pane.tabs.map { index to it.path } }
            .filter { (pane, path) -> picture.isAt(pane, path) }
    }
}
