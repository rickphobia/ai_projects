package com.rickphobia.ricknotes.viewer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShownWarningTest {
    @Test
    fun `the second tap of a double tap does not answer a warning that just came`() {
        var now = 5_000L
        val warning = ShownWarning { now }

        assertFalse("as it comes", warning.takesTaps)
        now += 599
        assertFalse("not read yet", warning.takesTaps)
        now += 1
        assertTrue("read", warning.takesTaps)
    }
}
