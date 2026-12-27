package com.rickphobia.ricknotes.core.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ScribbleEraseSwitchTest {
    private val stored = mutableMapOf<String, String>()
    private val source = SettingsSource { stored[it] }
    private val store = SettingsStore { key, value -> stored[key] = value }

    @Test
    fun `scribbling erases until it is turned off`() {
        assertTrue(ScribbleEraseSwitch.load(source))

        ScribbleEraseSwitch.save(store, on = false)
        assertFalse(ScribbleEraseSwitch.load(source))

        ScribbleEraseSwitch.save(store, on = true)
        assertTrue(ScribbleEraseSwitch.load(source))
    }

    @Test
    fun `a stored switch that isn't true or false is rejected with its key`() {
        stored[ScribbleEraseSwitch.KEY] = "yes"

        val error = assertThrows(InvalidSettingException::class.java) { ScribbleEraseSwitch.load(source) }

        assertEquals(ScribbleEraseSwitch.KEY, error.key)
    }
}
