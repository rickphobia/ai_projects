package com.rickphobia.ricknotes.core.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HoverDotSwitchTest {
    private val stored = mutableMapOf<String, String>()
    private val source = SettingsSource { stored[it] }
    private val store = SettingsStore { key, value -> stored[key] = value }

    @Test
    fun `the dot is on until it is turned off`() {
        assertTrue(HoverDotSwitch.load(source))

        HoverDotSwitch.save(store, on = false)
        assertFalse(HoverDotSwitch.load(source))

        HoverDotSwitch.save(store, on = true)
        assertTrue(HoverDotSwitch.load(source))
    }

    @Test
    fun `a stored switch that isn't true or false is rejected with its key`() {
        stored[HoverDotSwitch.KEY] = "yes"

        val error = assertThrows(InvalidSettingException::class.java) { HoverDotSwitch.load(source) }

        assertEquals(HoverDotSwitch.KEY, error.key)
    }
}
