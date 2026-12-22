package com.rickphobia.ricknotes.panes

import androidx.compose.runtime.saveable.SaverScope
import com.rickphobia.ricknotes.core.layout.Layout
import com.rickphobia.ricknotes.core.layout.TabPosition
import com.rickphobia.ricknotes.core.layout.placeOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenTabSwitchesTest {
    private val notes = "y1s1/circuit/notes.pdf"
    private val split = Layout().open(notes, TabPosition(0, 1f)).split()

    @Test
    fun `locking a Tab leaves the same Document in the other Pane unlocked`() {
        val switches = OpenTabSwitches()
        switches.of(0, notes).zoomLocked.value = true

        assertTrue(switches.of(0, notes).zoomLocked.value)
        assertFalse(switches.of(1, notes).zoomLocked.value)
        assertSame(switches.of(0, notes), switches.of(0, notes))
    }

    @Test
    fun `turning the tablet keeps the lock and the sidebar`() {
        val switches = OpenTabSwitches()
        switches.of(0, notes)
        switches.of(1, notes).zoomLocked.value = true
        switches.of(1, notes).sidebarOpen.value = true

        val saved = with(OpenTabSwitches.Saver) { SaverScope { true }.save(switches) }
        val restored = checkNotNull(OpenTabSwitches.Saver.restore(checkNotNull(saved)))

        assertFalse(restored.of(0, notes).zoomLocked.value)
        assertEquals(listOf(true, true, false), restored.of(1, notes).values())
    }

    @Test
    fun `locks saved by the version before the sidebar are dropped, not fatal`() {
        for (saved in listOf(listOf("0/$notes"), List(5) { "$it/$notes" })) {
            val restored = checkNotNull(OpenTabSwitches.Saver.restore(saved))

            assertEquals(listOf(false, false, false), restored.of(0, notes).values())
        }
    }

    @Test
    fun `closing the first Pane keeps the lock of the Tab left`() {
        val switches = OpenTabSwitches()
        switches.of(1, notes).zoomLocked.value = true

        val left = split.close(0, 0)
        switches.keepOpenTabs(left)

        assertTrue(switches.of(left.placeOf(0), notes).zoomLocked.value)
    }

    @Test
    fun `a Tab closed and opened again starts unlocked`() {
        val switches = OpenTabSwitches()
        switches.of(0, notes).zoomLocked.value = true
        switches.of(1, notes).zoomLocked.value = true

        switches.keepOpenTabs(split.close(1, 0))

        assertTrue(switches.of(0, notes).zoomLocked.value)
        assertFalse(switches.of(1, notes).zoomLocked.value)
    }
}
