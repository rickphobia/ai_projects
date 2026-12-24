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

    // The page itself can only be opened on a device.
    @Test
    fun `Jetpack Ink and its graphics library have the private parts InkBuffers reads`() {
        val (shapes, state, helper) = InkBuffers.WAY_TO_HELPER
        val ink = "androidx.ink.authoring"
        val read =
            mapOf(
                "$ink.InProgressStrokesView" to listOf(shapes),
                "$ink.InProgressShapesView" to listOf(state),
                "$ink.InProgressShapesView\$InitializedState" to listOf(helper),
                InkBuffers.HELPER to listOf(InkBuffers.UI_EXECUTOR, InkBuffers.VIEWPORT),
            )

        for ((name, fields) in read) {
            val declared = find(name).declaredFields.map { it.name }
            assertTrue("$name has $declared", declared.containsAll(fields))
        }
        assertTrue(find(InkBuffers.EXECUTOR).isInterface)
        val methods = find(InkBuffers.RENDERER).declaredMethods.map { it.name }
        assertTrue("$methods", methods.containsAll(listOf(InkBuffers.CLOSE, InkBuffers.IS_CLOSED)))
    }

    private fun find(name: String) = Class.forName(name, false, javaClass.classLoader)
}
