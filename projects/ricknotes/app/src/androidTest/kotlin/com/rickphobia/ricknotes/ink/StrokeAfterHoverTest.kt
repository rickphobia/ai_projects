package com.rickphobia.ricknotes.ink

import android.view.MotionEvent
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.panes.SideBySide
import com.rickphobia.ricknotes.panes.SideShare

/**
 * The first stroke after the pen hovered over the bar beside the page, or after a turn of the mouse wheel on it. Both
 * were lost while something took those events. CI doesn't run device tests, so run this on the emulator.
 */
internal class StrokeAfterHoverTest : PenPageTest() {
    private val leftOfTheBar: Around = { page ->
        SideBySide(SideShare("test", NoSettings), left = { page() }, right = {})
    }

    fun testAStrokeOnADocumentAfterHoveringOverTheBar() =
        onDocumentAt(FULL_SIZE, leftOfTheBar) { kept -> strokesAfter(::hoverOverTheBarAndBack, kept) }

    fun testAStrokeOnAQuestionAfterHoveringOverTheBar() =
        onQuestionAt(widthShare = 0.5f, leftOfTheBar) { kept -> strokesAfter(::hoverOverTheBarAndBack, kept) }

    fun testAStrokeOnAQuestionAfterAMouseWheelTurn() =
        onQuestion { kept -> strokesAfter({ window.turnWheel(700f, WRITTEN_Y) }, kept) }

    private fun strokesAfter(
        before: () -> Unit,
        kept: KeptStrokes,
    ) {
        repeat(TIMES) { done ->
            before()
            write()
            assertEquals("strokes kept", done + 1, kept(done + 1).size)
        }
    }

    private fun hoverOverTheBarAndBack() {
        val bar = activity.window.decorView.width / 2f
        for (x in listOf(700f, 1000f, bar, 1000f, 700f)) window.send(MotionEvent.ACTION_HOVER_MOVE, pen(x, WRITTEN_Y))
        window.send(MotionEvent.ACTION_HOVER_EXIT, pen(700f, WRITTEN_Y))
    }

    private object NoSettings : SettingsSource, SettingsStore {
        override fun read(key: String): String? = null

        override fun write(
            key: String,
            value: String,
        ) = Unit
    }

    private companion object {
        const val TIMES = 3
    }
}
