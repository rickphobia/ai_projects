package com.rickphobia.ricknotes.panes

import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Test

class SideShareTest {
    private class Settings :
        SettingsSource,
        SettingsStore {
        val values = mutableMapOf<String, String>()

        override fun read(key: String) = values[key]

        override fun write(
            key: String,
            value: String,
        ) {
            values[key] = value
        }
    }

    private val settings = Settings()

    private fun share(name: String = "scratch") = SideShare(name, settings)

    private fun assertShare(
        expected: Float,
        actual: Float,
    ) = assertEquals(expected, actual, 0.0001f)

    @Test
    fun `is half until it is dragged`() = assertShare(0.5f, share().on(WIDE))

    @Test
    fun `follows the finger`() {
        val share = share()
        share.drag(-0.1f, WIDE)
        share.drag(-0.05f, WIDE)
        assertShare(0.35f, share.on(WIDE))
    }

    @Test
    fun `stops at a quarter of a wide screen on either side`() {
        val share = share()
        share.drag(-0.9f, WIDE)
        assertShare(0.25f, share.on(WIDE))
        share.dragEnded()
        share.drag(0.9f, WIDE)
        assertShare(0.75f, share.on(WIDE))
    }

    @Test
    fun `each side keeps 240 dp`() {
        val share = share()
        share.drag(-0.9f, 640f)
        assertShare(240f / 640f, share.on(640f))
    }

    @Test
    fun `has no room to move where two sides hardly fit`() {
        val share = share()
        share.drag(-0.9f, 320f)
        assertShare(0.5f, share.on(320f))
    }

    @Test
    fun `a finger past the limit has to come back before the bar moves`() {
        val share = share()
        share.drag(-0.4f, WIDE)
        share.drag(0.1f, WIDE)
        assertShare(0.25f, share.on(WIDE))
        share.drag(0.1f, WIDE)
        assertShare(0.3f, share.on(WIDE))
    }

    @Test
    fun `comes back as it was left, for its own name only`() {
        share().run {
            drag(-0.2f, WIDE)
            dragEnded()
        }
        assertShare(0.3f, share().on(WIDE))
        assertShare(0.5f, share("other").on(WIDE))
    }

    @Test
    fun `a narrow screen doesn't change what was picked`() {
        val share = share()
        share.drag(-0.25f, WIDE)
        share.dragEnded()
        assertShare(0.3f, share.on(800f))
        assertShare(0.25f, share.on(WIDE))
    }

    @Test
    fun `made equal is kept too`() {
        share().run {
            drag(-0.2f, WIDE)
            dragEnded()
            makeEqual()
            assertShare(0.5f, on(WIDE))
        }
        assertShare(0.5f, share().on(WIDE))
    }

    @Test
    fun `a value that is no share is half`() {
        for (bad in listOf("", "wide", "NaN", "-1", "7")) {
            settings.values["side_share_scratch"] = bad
            assertShare(0.5f, share().on(WIDE))
        }
    }

    private companion object {
        const val WIDE = 1280f
    }
}
