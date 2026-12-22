package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.Scheduled
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class QuestionScrollTest {
    @get:Rule val temp = TemporaryFolder()
    private val clock =
        object : Clock {
            override fun nowMs() = 1L

            override fun schedule(
                delayMs: Long,
                task: () -> Unit,
            ) = Scheduled {}
        }
    private val pad by lazy { ScratchPad.open(temp.newFile("Week 1.pdf").toPath(), clock) }
    private val scrolls = QuestionScrolls()
    private var moves = 0

    private fun scroll(number: Int) = QuestionScroll(pad, number, scrolls).apply { moved = { moves++ } }

    @Test
    fun `a view with no width is skipped`() {
        val id = pad.newQuestion()
        val scroll = scroll(id)
        scroll.by(100f)
        scroll.resize(0, 0)
        scroll.by(100f)
        assertEquals(0f, scrolls[id])
        assertEquals(0, moves)
    }

    @Test
    fun `a Question the pad doesn't have is skipped`() {
        val scroll = scroll(7)
        scroll.resize(WIDTH_PX, HEIGHT_PX)
        scroll.by(100f)
        assertEquals(0f, scrolls[7])
        assertEquals(0, moves)
    }

    @Test
    fun `pixels move the Question by points, down for positive, and stop at both ends`() {
        val id = pad.newQuestion()
        val scroll = scroll(id)
        scroll.resize(WIDTH_PX, HEIGHT_PX)
        scroll.by(100f)
        assertEquals(50f, scrolls[id])
        scroll.by(-40f)
        assertEquals(30f, scrolls[id])
        scroll.by(-1_000f)
        assertEquals(0f, scrolls[id])
        scroll.by(100_000f)
        assertEquals(ScratchPad.START_HEIGHT_PT - HEIGHT_PX / 2f, scrolls[id])
        assertEquals(4, moves)
    }

    private companion object {
        // Two pixels a point.
        const val WIDTH_PX = Paper.WIDTH_PT * 2
        const val HEIGHT_PX = 600
    }
}
