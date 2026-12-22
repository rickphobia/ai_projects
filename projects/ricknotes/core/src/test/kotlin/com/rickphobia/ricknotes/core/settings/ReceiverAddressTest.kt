package com.rickphobia.ricknotes.core.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ReceiverAddressTest {
    private val stored = mutableMapOf<String, String>()

    private fun problem(typed: String): InvalidSettingException =
        assertThrows(typed, InvalidSettingException::class.java) { ReceiverAddress.parse(typed) }

    @Test
    fun `never saved means off, as after an update from an older build`() {
        assertNull(ReceiverAddress.load(stored::get))
    }

    @Test
    fun `an address is kept without its last slash and posts to send`() {
        val typed = mapOf(" https://example.test/ " to "", "HTTPS://example.test:8443/notes" to ":8443/notes")
        for ((text, rest) in typed) {
            ReceiverAddress.save(stored::set, ReceiverAddress.parse(text))
            val loaded = checkNotNull(ReceiverAddress.load(stored::get))
            assertEquals("https://example.test$rest/send", loaded.sendUrl.replace("HTTPS", "https"))
            assertEquals(ReceiverAddress.parse(text), loaded)
        }
    }

    @Test
    fun `saving a blank address turns it off`() {
        ReceiverAddress.save(stored::set, ReceiverAddress.parse("https://example.test"))
        ReceiverAddress.save(stored::set, ReceiverAddress.parse("  "))
        assertNull(ReceiverAddress.load(stored::get))
    }

    @Test
    fun `each unusable address says what is wrong`() {
        val reasons =
            mapOf(
                "http://example.test" to "doesn't start with https://",
                "example.test" to "doesn't start with https://",
                "example.test:8443" to "doesn't start with https://",
                "https://" to "isn't a web address",
                "https://example test" to "isn't a web address",
                "https://exa_mple.test" to "has no valid computer name after https://",
                "https://me:word@example.test" to "has a user name or password in it",
                "https://example.test:99999" to "has a port that isn't between 1 and 65535",
                "https://example.test/?key=1" to "has a ? or # part",
            )
        assertEquals(reasons, reasons.keys.associateWith { problem(it).reason })
    }

    @Test
    fun `neither an error nor the address itself prints the address`() {
        val error = problem("https://example test/private")
        assertFalse(error.stackTraceToString().contains("example"))
        assertFalse("${ReceiverAddress.parse("https://example.test")}".contains("example"))
    }
}
