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

    // InkInternals reads these by name. The page itself can only be opened on a device.
    @Test
    fun `Jetpack Ink has the private fields InkInternals reads`() {
        val ink = "androidx.ink.authoring"
        val helper = "$ink.internal.CanvasInProgressStrokesRenderHelperV33"
        val read =
            mapOf(
                "$ink.InProgressStrokesView" to listOf("inProgressShapesView"),
                "$ink.InProgressShapesView" to listOf("initializedState"),
                "$ink.InProgressShapesView\$InitializedState" to listOf("renderHelper"),
                helper to listOf("surfaceListener", "renderThreadExecutor", "currentViewport"),
                "$helper\$ScheduledExecutorImpl" to listOf("thread"),
                "$helper\$Viewport" to listOf("buffersState"),
            )

        for ((name, fields) in read) {
            val declared = Class.forName(name, false, javaClass.classLoader).declaredFields.map { it.name }
            assertTrue("$name has $declared", declared.containsAll(fields))
        }
    }
}
