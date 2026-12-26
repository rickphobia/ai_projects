@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.ink

import android.view.MotionEvent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.viewer.QuestionPlace

/** Scribbling over a stroke to erase it. CI runs this only at night, so run this on the emulator. */
internal class ScribbleEraseTest : PenPageTest() {
    private var on by mutableStateOf(true)

    private val withSetting: Around = { page -> CompositionLocalProvider(LocalScribbleErase provides on) { page() } }

    fun testItErasesOnADocumentAndOneUndoBringsTheStrokeBack() =
        onDocument { kept ->
            writeAndScribble(kept)
            assertNoInk(kept)
            instrumentation.runOnMainSync { ink.undo() }
            assertWholeStrokes(1, kept(1))
            instrumentation.runOnMainSync { ink.redo() }
            assertNoInk(kept)
        }

    fun testItErasesOnAQuestionAndOneUndoBringsTheStrokeBack() = erasesOnAQuestion()

    fun testItDoesOnAZoomedQuestion() {
        opensAt = QuestionPlace(zoom = 2f)
        erasesOnAQuestion()
    }

    fun testWritingGoesOnAfterIt() =
        onDocument { kept ->
            writeAndScribble(kept)
            write()
            assertWholeStrokes(1, kept(1))
        }

    fun testBesideTheStrokeItIsInk() =
        onDocument { kept ->
            write()
            scribble(WRITTEN_Y + 210f)
            assertEquals("the stroke and the zigzag", 2, kept(2).size)
        }

    fun testTurnedOffItIsInkOnADocument() {
        on = false
        onDocumentAt(FULL_SIZE, withSetting) { staysInk(it) }
    }

    fun testTurnedOffItIsInkOnAQuestion() {
        on = false
        onQuestionAt(widthShare = 1f, withSetting) { staysInk(it) }
    }

    private fun erasesOnAQuestion() =
        onQuestion { kept ->
            writeAndScribble(kept)
            assertNoInk(kept)
            instrumentation.runOnMainSync { open.pad.undo(question) }
            assertWholeStrokes(1, kept(1))
        }

    private fun staysInk(kept: KeptStrokes) {
        writeAndScribble(kept)
        assertEquals("the stroke and the zigzag", 2, kept(2).size)
    }

    private fun writeAndScribble(kept: KeptStrokes) {
        write()
        assertWholeStrokes(1, kept(1))
        scribble(WRITTEN_Y)
    }

    /** Up and down over all [write] leaves, if it is at [y]: one swing for each frame. */
    private fun scribble(y: Float) {
        val corners =
            (0..SWINGS).map {
                val side = if (it % 2 == 0) 1 else -1
                pen(480f + it * 440f / SWINGS, y + side * SWING_PX / 2)
            }
        window.send(MotionEvent.ACTION_DOWN, corners.first())
        for (corner in corners.drop(1)) window.send(MotionEvent.ACTION_MOVE, corner)
        window.send(MotionEvent.ACTION_UP, corners.last())
    }

    private companion object {
        const val SWINGS = 14

        /** So long that the line [write] leaves isn't taken for an axis. */
        const val SWING_PX = 240f
    }
}
