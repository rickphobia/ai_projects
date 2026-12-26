package com.rickphobia.ricknotes.core.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EraserRingSwitchTest {
    private val stored = mutableMapOf<String, String>()
    private val source = SettingsSource { stored[it] }
    private val store = SettingsStore { key, value -> stored[key] = value }

    @Test
    fun `the ring is on until it is turned off`() {
        assertTrue(EraserRingSwitch.load(source))

        EraserRingSwitch.save(store, on = false)
        assertFalse(EraserRingSwitch.load(source))

        EraserRingSwitch.save(store, on = true)
        assertTrue(EraserRingSwitch.load(source))
    }

    @Test
    fun `who turned the dot off before it was a ring has no ring`() {
        stored["hover_dot"] = "false"
        assertFalse(EraserRingSwitch.load(source))
    }

    @Test
    fun `a stored switch that isn't true or false is rejected with its key`() {
        stored[EraserRingSwitch.KEY] = "yes"

        val error = assertThrows(InvalidSettingException::class.java) { EraserRingSwitch.load(source) }

        assertEquals(EraserRingSwitch.KEY, error.key)
    }
}
