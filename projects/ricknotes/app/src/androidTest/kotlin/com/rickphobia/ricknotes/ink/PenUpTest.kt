@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import java.util.concurrent.CountDownLatch

/**
 * A stroke is kept the moment the pen lifts, however late Jetpack Ink hands it back: a page that goes away before
 * then would lose it. CI doesn't run device tests, so run this on the emulator.
 */
internal class PenUpTest : PenPageTest() {
    private val inkGoesOn = CountDownLatch(1)

    override fun tearDown() {
        inkGoesOn.countDown()
        super.tearDown()
    }

    fun testDocumentKeepsAStrokeInkHasNotHandedBack() = onDocument(::keptOnceBeforeAndAfterInkHandsItBack)

    fun testRedoKeepsAStrokeInkHasNotHandedBack() = onRedoPad(::keptOnceBeforeAndAfterInkHandsItBack)

    fun testDocumentKeepsAStrokeWhosePageClosesFirst() = onDocument(::keptWhenThePageCloses)

    fun testRedoKeepsAStrokeWhosePadClosesFirst() = onRedoPad(::keptWhenThePageCloses)

    fun testRedoKeepsEachCardsStrokesWithThatCard() {
        val cards = List(2) { mutableStateListOf<DrawnStroke>() }
        var card by mutableIntStateOf(0)
        show { RedoPad(cards[card]) }
        write()
        instrumentation.runOnMainSync { card = 1 }
        SystemClock.sleep(NEXT_CARD_MS)
        write()
        var kept = emptyList<Int>()
        instrumentation.runOnMainSync { kept = cards.map { it.size } }
        assertEquals("strokes on each card", listOf(1, 1), kept)
    }

    fun testUndoRemovesAStrokeInkHasNotHandedBack() =
        onDocument { kept ->
            write()
            assertWholeStrokes(1, kept(1))
            holdInk()
            write()
            assertWholeStrokes(2, kept(2))
            instrumentation.runOnMainSync(ink::undo)
            assertWholeStrokes(1, kept(1))
            inkGoesOn.countDown()
            assertWholeStrokes(1, kept(1))
            instrumentation.runOnMainSync(ink::redo)
            assertWholeStrokes(2, kept(2))
        }

    private fun keptOnceBeforeAndAfterInkHandsItBack(kept: KeptStrokes) {
        holdInk()
        write()
        assertWholeStrokes(1, kept(1))
        inkGoesOn.countDown()
        assertWholeStrokes(1, kept(1))
        write()
        assertWholeStrokes(2, kept(2))
    }

    private fun keptWhenThePageCloses(kept: KeptStrokes) {
        holdInk()
        write()
        instrumentation.runOnMainSync { activity.setContentView(View(activity)) }
        inkGoesOn.countDown()
        assertWholeStrokes(1, kept(1))
    }

    // Ink hands nothing back while its thread waits.
    private fun holdInk() =
        Thread
            .getAllStackTraces()
            .keys
            .filterIsInstance<HandlerThread>()
            .filter { it.name.endsWith("_Render") }
            .forEach { Handler(it.looper).post(inkGoesOn::await) }

    private companion object {
        const val NEXT_CARD_MS = 500L
    }
}
