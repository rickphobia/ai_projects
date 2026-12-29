package com.rickphobia.ricknotes.viewer

import androidx.compose.runtime.derivedStateOf
import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.InkClip
import com.rickphobia.ricknotes.core.session.InkLanding
import com.rickphobia.ricknotes.core.session.PageOffset
import com.rickphobia.ricknotes.core.session.PasteSpot
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.core.session.SharedSessions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OpenPadRedoTest {
    @get:Rule val temp = TemporaryFolder()

    // Delayed saves never come: only an explicit save writes.
    private val clock =
        object : Clock {
            override fun nowMs() = 1L

            override fun schedule(
                delayMs: Long,
                task: () -> Unit,
            ) = Scheduled {}
        }

    private fun ScratchPad.write(
        id: Int,
        y: Float,
    ) = QuestionStroke(this, id).run {
        sample(StrokePoint(10f, y, 1f, 0))
        keep(InkTool.Pen(PenColour.BLACK), 1L)
    }

    @Test
    fun `reopening a pad before its save ends keeps the session, takes ink again and restores Question Redo`() {
        val queuedSaves = mutableListOf<() -> Unit>()
        val queuedPads = SharedSessions<OpenPad>({ it.pad }, { save -> queuedSaves.add(save) })
        val target = OpenPad(temp.newFile("other.pdf").toPath(), clock)
        val targetNumber = target.pad.newQuestion()
        val redo = derivedStateOf { target.history(targetNumber).canRedo }

        val path = temp.newFile("Week 1.pdf").toPath()
        val source = queuedPads.open(path) { OpenPad(path, clock, queuedPads) }.also { it.tabChanged() }
        val sourceNumber = source.pad.newQuestion()
        source.pad.write(sourceNumber, 10f)
        val side = source.side(sourceNumber)
        val strokes = source.pad.question(sourceNumber).strokes
        val clip = checkNotNull(InkClip.cut(side, setOf(strokes.single().id)) { side })
        val spot = PasteSpot(QUESTION_PAGE, PagePoint(100f, 100f), 595f, null)
        checkNotNull(clip.pasteOn(target.side(targetNumber), spot))
        assertTrue(source.history(sourceNumber).undo())
        assertTrue(redo.value)
        val revision = source.revision

        queuedPads.close(path) {}
        source.tabChanged()
        assertFalse(side.takesInk)
        assertFalse(redo.value)
        assertEquals(1, queuedSaves.size)

        val reopened = queuedPads.open(path) { OpenPad(path, clock, queuedPads) }.also { it.tabChanged() }
        assertSame(source, reopened)
        assertTrue(reopened.side(sourceNumber).takesInk)
        assertTrue(redo.value)
        assertEquals(revision, reopened.revision)

        // The close's save running late must not drop the reopened pad.
        queuedSaves.forEach { it() }
        assertTrue(reopened.side(sourceNumber).takesInk)
        assertTrue(redo.value)
        val reopenedSide = reopened.side(sourceNumber)
        val restored = source.pad.question(sourceNumber).strokes
        val landing = InkLanding(QUESTION_PAGE, null, PageOffset(5f, 5f))
        assertTrue(reopenedSide.move(setOf(restored.single().id), emptySet(), landing))
        queuedPads.close(path) {}
        reopened.tabChanged()
        assertFalse(reopenedSide.takesInk)
    }
}
