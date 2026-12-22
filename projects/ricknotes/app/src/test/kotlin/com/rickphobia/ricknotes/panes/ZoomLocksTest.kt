package com.rickphobia.ricknotes.panes

import androidx.compose.runtime.saveable.SaverScope
import com.rickphobia.ricknotes.core.layout.Layout
import com.rickphobia.ricknotes.core.layout.TabPosition
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoomLocksTest {
    private val notes = "y1s1/circuit/notes.pdf"
    private val split = Layout().open(notes, TabPosition(0, 1f)).split()

    @Test
    fun `locking a Tab leaves the same Document in the other Pane unlocked`() {
        val locks = ZoomLocks()
        locks.of(0, notes).value = true

        assertTrue(locks.of(0, notes).value)
        assertFalse(locks.of(1, notes).value)
        assertSame(locks.of(0, notes), locks.of(0, notes))
    }

    @Test
    fun `turning the tablet keeps the locks`() {
        val locks = ZoomLocks()
        locks.of(0, notes)
        locks.of(1, notes).value = true

        val saved = with(ZoomLocks.Saver) { SaverScope { true }.save(locks) }
        val restored = checkNotNull(ZoomLocks.Saver.restore(checkNotNull(saved)))

        assertFalse(restored.of(0, notes).value)
        assertTrue(restored.of(1, notes).value)
    }

    @Test
    fun `a Tab closed and opened again starts unlocked`() {
        val locks = ZoomLocks()
        locks.of(0, notes).value = true
        locks.of(1, notes).value = true

        locks.keepOpenTabs(split.close(1, 0))

        assertTrue(locks.of(0, notes).value)
        assertFalse(locks.of(1, notes).value)
    }
}
