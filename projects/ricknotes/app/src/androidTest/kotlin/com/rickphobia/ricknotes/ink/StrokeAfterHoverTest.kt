package com.rickphobia.ricknotes.ink

import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.panes.SideBySide
import com.rickphobia.ricknotes.panes.SideShare
import com.rickphobia.ricknotes.viewer.mouseWheel

/**
 * The first stroke after the pen hovered over the bar beside the page, or after a turn of the mouse wheel on it. Both
 * were lost while something took those events. A hover that jumps from one page to the other in a single event reaches
 * both, and Compose then leaves one of them out until every touch has lifted: that page still gets its stroke. CI
 * runs this only at night, so run this on the emulator.
 */
internal class StrokeAfterHoverTest : SplitPenTest() {
    private val leftOfTheBar: Around = { page ->
        SideBySide(SideShare("test", NoSettings), left = { page() }, right = {})
    }

    fun testAStrokeOnADocumentAfterHoveringOverTheBar() =
        onDocumentAt(FULL_SIZE, leftOfTheBar) { kept -> strokesAfter(::hoverOverTheBarAndBack, kept) }

    fun testAStrokeOnAQuestionAfterHoveringOverTheBar() =
        onQuestionAt(widthShare = 0.5f, leftOfTheBar) { kept -> strokesAfter(::hoverOverTheBarAndBack, kept) }

    // The worst case, where the turn is taken: the real pages leave it.
    fun testAStrokeOnADocumentAfterAMouseWheelTurn() =
        onDocumentAt(FULL_SIZE, { page -> Box(Modifier.fillMaxSize().mouseWheel { _, _ -> }) { page() } }) { kept ->
            strokesAfter({ window.turnWheel(700f, WRITTEN_Y) }, kept)
        }

    fun testAStrokeOnAQuestionAfterAMouseWheelTurn() =
        onQuestion { kept -> strokesAfter({ window.turnWheel(700f, WRITTEN_Y) }, kept) }

    fun testAStrokeOnADocumentAfterAJumpFromTheOtherPage() = onDocumentAt(PAGE, onTheLeft, ::jumpAndWriteOnBoth)

    fun testAStrokeOnARedoPadAfterAJumpFromTheOtherPage() = onRedoPadAt(onTheLeft, ::jumpAndWriteOnBoth)

    fun testAStrokeOnAQuestionAfterAJumpFromTheOtherPage() = onQuestionAt(HALF, onTheLeft, ::jumpAndWriteOnBoth)

    private fun jumpAndWriteOnBoth(kept: KeptStrokes) {
        repeat(TIMES) { done ->
            for (side in listOf(LEFT, RIGHT)) {
                for (x in listOf(LEFT.penX, RIGHT.penX, side.penX)) {
                    window.send(MotionEvent.ACTION_HOVER_MOVE, pen(x, WRITTEN_Y))
                }
                window.send(MotionEvent.ACTION_DOWN, pen(side.penX, WRITTEN_Y))
                window.send(MotionEvent.ACTION_MOVE, pen(side.penX + 200f, WRITTEN_Y))
                window.send(MotionEvent.ACTION_UP, pen(side.penX + 400f, WRITTEN_Y))
            }
            assertWholeStrokes(done + 1, kept(done + 1))
            assertEquals("strokes kept on the other page", done + 1, other.size)
        }
    }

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
