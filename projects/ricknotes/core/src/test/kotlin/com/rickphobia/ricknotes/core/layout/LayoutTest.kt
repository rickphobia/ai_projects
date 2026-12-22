package com.rickphobia.ricknotes.core.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutTest {
    private val start = TabPosition(pageIndex = 0, zoom = 1f)

    private fun opened(vararg paths: String) = paths.fold(Layout()) { layout, path -> layout.open(path, start) }

    private fun Layout.paths() = panes.single().tabs.map { it.path }

    @Test
    fun `an empty Layout has no Pane and no selected Tab`() {
        assertTrue(Layout().panes.isEmpty())
        assertNull(Layout().selectedTab)
    }

    @Test
    fun `opening a Document adds a Tab after the others and selects it`() {
        val layout = opened("Y1/a.pdf", "Y1/b.pdf")

        assertEquals(listOf("Y1/a.pdf", "Y1/b.pdf"), layout.paths())
        assertEquals("Y1/b.pdf", layout.selectedTab?.path)
    }

    @Test
    fun `a new Tab starts at the position it is opened at`() {
        val layout = Layout().open("Y1/a.pdf", TabPosition(pageIndex = 4, zoom = 2f))

        assertEquals(Tab("Y1/a.pdf", TabPosition(4, 2f)), layout.selectedTab)
    }

    @Test
    fun `opening a Document that is already open selects its Tab where it was`() {
        val layout =
            opened("Y1/a.pdf", "Y1/b.pdf")
                .moved(0, 0, TabPosition(7, 1.5f))
                .open("Y1/a.pdf", start)

        assertEquals(listOf("Y1/a.pdf", "Y1/b.pdf"), layout.paths())
        assertEquals(Tab("Y1/a.pdf", TabPosition(7, 1.5f)), layout.selectedTab)
    }

    @Test
    fun `opening at a position moves an open Tab there too`() {
        val layout = opened("Y1/a.pdf", "Y1/b.pdf").openAt("Y1/a.pdf", TabPosition(9, 1.5f))

        assertEquals(listOf("Y1/a.pdf", "Y1/b.pdf"), layout.paths())
        assertEquals(Tab("Y1/a.pdf", TabPosition(9, 1.5f)), layout.selectedTab)
    }

    @Test
    fun `selecting a Tab keeps every Tab's position`() {
        val layout =
            opened("Y1/a.pdf", "Y1/b.pdf")
                .moved(0, 1, TabPosition(3, 1f))
                .select(0, 0)

        assertEquals("Y1/a.pdf", layout.selectedTab?.path)
        assertEquals(
            TabPosition(3, 1f),
            layout.panes
                .single()
                .tabs[1]
                .position,
        )
    }

    @Test
    fun `closing the selected Tab selects the one that took its place`() {
        val layout = opened("a.pdf", "b.pdf", "c.pdf").select(0, 1).close(0, 1)

        assertEquals(listOf("a.pdf", "c.pdf"), layout.paths())
        assertEquals("c.pdf", layout.selectedTab?.path)
    }

    @Test
    fun `closing the selected last Tab selects the one before it`() {
        val layout = opened("a.pdf", "b.pdf", "c.pdf").close(0, 2)

        assertEquals("b.pdf", layout.selectedTab?.path)
    }

    @Test
    fun `closing a Tab before the selected one keeps the selection`() {
        val layout = opened("a.pdf", "b.pdf", "c.pdf").close(0, 0)

        assertEquals("c.pdf", layout.selectedTab?.path)
    }

    @Test
    fun `closing the last Tab closes the Pane, leaving an empty Layout`() {
        assertEquals(Layout(), opened("a.pdf").close(0, 0))
    }

    @Test
    fun `selecting or closing a Tab that isn't there changes nothing`() {
        val layout = opened("a.pdf")

        assertEquals(layout, layout.select(0, 3))
        assertEquals(layout, layout.close(1, 0))
        assertEquals(layout, layout.moved(0, -1, start))
    }

    @Test
    fun `split opens the current Document in a second Pane at the same page, focused`() {
        val layout = opened("a.pdf", "b.pdf").moved(0, 1, TabPosition(6, 2f)).split()

        assertEquals(2, layout.panes.size)
        assertEquals(listOf("a.pdf", "b.pdf"), layout.panes[0].tabs.map { it.path })
        assertEquals(Pane(listOf(Tab("b.pdf", TabPosition(6, 2f))), 0), layout.panes[1])
        assertEquals(1, layout.focused)
        assertEquals("b.pdf", layout.selectedTab?.path)
    }

    @Test
    fun `split with two Panes open opens the Document in the other Pane, never a third`() {
        val layout =
            opened("a.pdf")
                .split()
                .open("c.pdf", start)
                .moved(1, 1, TabPosition(4, 1f))
                .split()

        assertEquals(2, layout.panes.size)
        assertEquals(listOf("a.pdf", "c.pdf"), layout.panes[0].tabs.map { it.path })
        assertEquals(Tab("c.pdf", TabPosition(4, 1f)), layout.panes[0].selectedTab)
        assertEquals(0, layout.focused)
    }

    @Test
    fun `split to a Pane where the Document is already open moves its Tab to the same page`() {
        val layout =
            opened("a.pdf")
                .split()
                .moved(1, 0, TabPosition(8, 1f))
                .split()

        assertEquals(listOf("a.pdf"), layout.panes[0].tabs.map { it.path })
        assertEquals(TabPosition(8, 1f), layout.panes[0].selectedTab.position)
    }

    @Test
    fun `split with nothing open changes nothing`() {
        assertEquals(Layout(), Layout().split())
    }

    @Test
    fun `a Document opened goes to the Focused Pane`() {
        val layout = opened("a.pdf").split().focus(0).open("c.pdf", start)

        assertEquals(listOf("a.pdf", "c.pdf"), layout.panes[0].tabs.map { it.path })
        assertEquals(listOf("a.pdf"), layout.panes[1].tabs.map { it.path })
        assertEquals("c.pdf", layout.selectedTab?.path)
    }

    @Test
    fun `focusing a Pane that isn't there changes nothing`() {
        val layout = opened("a.pdf")

        assertEquals(layout, layout.focus(1))
    }

    @Test
    fun `closing a Pane's last Tab closes that Pane and focuses the one left`() {
        val split = opened("a.pdf").split().open("c.pdf", start).focus(0)

        val firstClosed = split.close(0, 0)
        assertEquals(1, firstClosed.panes.size)
        assertEquals(listOf("a.pdf", "c.pdf"), firstClosed.paths())
        assertEquals(0, firstClosed.focused)

        val secondClosed = split.focus(1).close(1, 1).close(1, 0)
        assertEquals(listOf("a.pdf"), secondClosed.paths())
        assertEquals(0, secondClosed.focused)
    }

    @Test
    fun `a Pane keeps its place when the one before it closes, and the next one takes the free place`() {
        val split = opened("a.pdf").split().open("c.pdf", start)
        assertEquals(listOf(0, 1), split.panes.indices.map(split::placeOf))

        val left = split.close(0, 0)
        assertEquals(1, left.placeOf(0))
        assertEquals(0, left.paneAt(1))
        assertEquals(null, left.paneAt(0))

        assertEquals(listOf(1, 0), left.split().run { panes.indices.map(::placeOf) })
        assertEquals(0, split.close(1, 1).close(1, 0).placeOf(0))
    }
}

class LayoutDividerAndMovingTest {
    private val start = TabPosition(pageIndex = 0, zoom = 1f)

    private fun twoPanes() =
        Layout()
            .open("a.pdf", TabPosition(3, 2f))
            .split()
            .open("b.pdf", start)
            .open("c.pdf", start)

    private fun Layout.paths(pane: Int) = panes[pane].tabs.map { it.path }

    @Test
    fun `the divider starts in the middle and moves`() {
        assertEquals(EQUAL_PANES, Layout().divider)
        assertEquals(0.3f, twoPanes().setDivider(0.3f).divider)
    }

    @Test
    fun `the divider stops where either Pane would get too small`() {
        assertEquals(MIN_PANE_SHARE, twoPanes().setDivider(0.01f).divider)
        assertEquals(1 - MIN_PANE_SHARE, twoPanes().setDivider(2f).divider)
    }

    @Test
    fun `making the Panes equal puts the divider back in the middle`() {
        assertEquals(EQUAL_PANES, twoPanes().setDivider(0.7f).makeEqual().divider)
    }

    @Test
    fun `a moved Tab goes after the other Pane's Tabs at its position, selected and focused`() {
        val layout = twoPanes().setDivider(0.4f).moveToOtherPane(1, 1)

        assertEquals(listOf("a.pdf", "b.pdf"), layout.paths(0))
        assertEquals(listOf("a.pdf", "c.pdf"), layout.paths(1))
        assertEquals(0, layout.focused)
        assertEquals(Tab("b.pdf", start), layout.selectedTab)
        assertEquals(0.4f, layout.divider)
    }

    @Test
    fun `a Tab moved onto its Document's Tab in the other Pane brings its position there`() {
        val layout = twoPanes().moved(1, 0, TabPosition(9, 1.5f)).moveToOtherPane(1, 0)

        assertEquals(listOf("a.pdf"), layout.paths(0))
        assertEquals(TabPosition(9, 1.5f), layout.selectedTab?.position)
        assertEquals(listOf("b.pdf", "c.pdf"), layout.paths(1))
    }

    @Test
    fun `moving a Pane's last Tab closes that Pane`() {
        val layout =
            Layout()
                .open("a.pdf", start)
                .split()
                .open("b.pdf", start)
                .focus(0)
                .moveToOtherPane(0, 0)

        assertEquals(1, layout.panes.size)
        assertEquals(listOf("a.pdf", "b.pdf"), layout.paths(0))
        assertEquals("a.pdf", layout.selectedTab?.path)
        assertEquals(0, layout.focused)
        assertEquals("the Pane left keeps its place", 1, layout.placeOf(0))
    }

    @Test
    fun `with one Pane, or a Tab that isn't there, moving changes nothing`() {
        val one = Layout().open("a.pdf", start)

        assertEquals(one, one.moveToOtherPane(0, 0))
        assertEquals(twoPanes(), twoPanes().moveToOtherPane(1, 5))
    }
}
