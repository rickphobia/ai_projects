package com.rickphobia.ricknotes.ink

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * `ink/SafeInkClose` and `ink/PenInputs` depend on how one version of Jetpack Ink works inside, and only device tests
 * can check that.
 */
class InkVersionTest {
    @Test
    fun `Jetpack Ink is the version SafeInkClose and PenInputs were checked with`() {
        val versions = File("../gradle/libs.versions.toml").readLines()

        assertTrue(
            "Jetpack Ink changed. Do what docs/decisions/0014-hold-inks-thread-while-it-closes.md says under " +
                "\"When Jetpack Ink changes\", then put the new version here.",
            "ink = \"1.0.0\"" in versions,
        )
    }
}
