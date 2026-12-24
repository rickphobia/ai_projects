@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.os.SystemClock
import com.rickphobia.ricknotes.shell

/** The Redo pad when the student changes Android's display size while it is open. */
internal class RedoPadSizeTest : PenPageTest() {
    override fun tearDown() {
        instrumentation.uiAutomation.shell("wm density reset")
        super.tearDown()
    }

    fun testInkStaysUnderThePenAfterANewDisplaySize() =
        onRedoPad { kept ->
            write()
            assertWholeStrokes(1, kept(1))
            val larger = activity.resources.configuration.densityDpi * 5 / 4
            instrumentation.uiAutomation.shell("wm density $larger")
            SystemClock.sleep(TURNED_MS)
            assertEquals("larger", larger, activity.resources.configuration.densityDpi)

            write()
            val after = kept(2).last()
            assertWholeStrokes(1, listOf(after))
            assertEquals("across: $after", 500f, after.left, TOLERANCE_PX)
            assertEquals("down: $after", WRITTEN_Y, after.top, TOLERANCE_PX)
        }

    private companion object {
        const val TURNED_MS = 2_000L
    }
}
