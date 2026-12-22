package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.scratch.AskedQuestions
import com.rickphobia.ricknotes.core.scratch.AskedQueue
import com.rickphobia.ricknotes.core.scratch.ReceivedItems
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.core.session.SharedSessions
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AskedStateTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Week 1.pdf") }
    private val asked by lazy { temp.newFolder("Week 1.pdf.scratch", "asked") }

    // Sends run at once. Delayed saves never come: only an explicit save writes.
    private val clock =
        object : Clock {
            override fun nowMs() = NOW

            override fun schedule(
                delayMs: Long,
                task: () -> Unit,
            ) = Scheduled {}.also { if (delayMs == 0L) task() }
        }
    private val views =
        object : ScratchViews {
            override fun load(
                documentPath: String,
                pane: Int,
            ) = null

            override fun save(
                documentPath: String,
                pane: Int,
                view: ScratchView,
            ) = Unit
        }
    private var queue = AskedQueue { NOW }
    private var penIsBusy = false
    private var height = 100f
    private var whileMeasuring = {}

    private class Opened(
        val panel: ScratchPanelState,
        val state: AskedState,
    ) {
        val pad: ScratchPad get() = checkNotNull(panel.held).pad

        fun askedOn(id: Int) = pad.question(id).asked?.askedId

        fun waiting() = state.waiting().map { it.id }
    }

    /** Opens the panel as after a restart, or a turned screen if [turned], runs [use] and closes it again. */
    private fun open(
        turned: Boolean = false,
        use: suspend Opened.() -> Unit,
    ) = runBlocking {
        if (!turned) queue = AskedQueue { NOW }
        val pads = SharedSessions<OpenPad>({ it.pad }, { save -> save() })
        val panel = ScratchPanelState(pdf.path, 0, pads, clock, views) { _, _ -> }
        val received = ReceivedItems(temp.root.toPath().resolve("private"), pdf.toPath())
        val measure: suspend (Any) -> Float = {
            whileMeasuring()
            height
        }
        val folder = AskedQuestions(pdf.toPath(), received.asked)
        val state = AskedState(panel, folder, queue, { penIsBusy }, measure) { _, _ -> }
        val tab = launch(start = CoroutineStart.UNDISPATCHED) { panel.hold() }
        withTimeout(WAIT_MS) { while (panel.held == null) yield() }
        Opened(panel, state).use()
        tab.cancelAndJoin()
    }

    private fun arrive(id: Long) = File(asked, "$id.md").writeText("Find V.")

    private fun ScratchPad.write(id: Int) =
        QuestionStroke(this, id).run {
            sample(StrokePoint(10f, 300f, 1f, 0))
            keep(InkTool.Pen(PenColour.BLACK), 1L)
        }

    @Test
    fun `a question opens by itself on a blank page, with room to write below it`() =
        open {
            arrive(FIRST)
            state.look()
            assertEquals(1, panel.selected)
            assertEquals(FIRST, askedOn(1))
            assertEquals(100f + ScratchPad.START_HEIGHT_PT, pad.question(1).heightPt)
            assertEquals(emptyList<Long>(), waiting())
        }

    @Test
    fun `it waits while there is unsent ink, also ink added after a Send`() =
        open {
            pad.write(1)
            arrive(FIRST)
            state.look()
            pad.send(1, ScratchSend.SURE) {}
            pad.write(1)
            arrive(SECOND)
            state.look()
            assertEquals(1, panel.selected)
            assertNull(askedOn(1))
            assertEquals(listOf(FIRST, SECOND), waiting())
            state.openNext()
            assertEquals(2, panel.selected)
            assertEquals(FIRST, askedOn(2))
        }

    @Test
    fun `it opens by itself on a sent page, also after a restart`() {
        open {
            pad.write(1)
            pad.send(1, ScratchSend.STUCK) {}
            arrive(FIRST)
            state.look()
            assertEquals(2, panel.selected)
            pad.write(2)
            pad.send(2, ScratchSend.SURE) {}
        }
        open {
            panel.selected = 2
            arrive(SECOND)
            state.look()
            assertEquals(3, panel.selected)
            assertEquals(FIRST to SECOND, askedOn(2) to askedOn(3))
        }
    }

    @Test
    fun `it waits while the pen is near, and opens once it is away`() =
        open {
            penIsBusy = true
            arrive(FIRST)
            state.look()
            assertNull(askedOn(1))
            assertEquals(listOf(FIRST), waiting())
            penIsBusy = false
            state.look()
            assertEquals(FIRST, askedOn(1))
        }

    @Test
    fun `once writing began it waits for a tap, also after that ink is sent`() =
        open {
            penIsBusy = true
            arrive(FIRST)
            state.look()
            pad.write(1)
            penIsBusy = false
            state.look()
            pad.send(1, ScratchSend.SURE) {}
            state.look()
            assertEquals(1, panel.selected)
            assertEquals(listOf(FIRST), waiting())
        }

    @Test
    fun `writing that begins as the question is read keeps the page`() =
        open {
            whileMeasuring = { pad.write(1) }
            arrive(FIRST)
            state.look()
            assertEquals(1, panel.selected)
            assertNull(askedOn(1))
        }

    @Test
    fun `a second question doesn't take away one that is being read, and the badge goes between them`() =
        open {
            arrive(FIRST)
            state.look()
            arrive(SECOND)
            state.look()
            assertEquals(FIRST, askedOn(1))
            state.openNext()
            assertEquals(SECOND, askedOn(1))
            assertEquals("no page is numbered before its first stroke", listOf(1), pad.ids)
            assertEquals(listOf(FIRST), waiting())
            state.openNext()
            assertEquals(FIRST, askedOn(1))
        }

    @Test
    fun `plus gives a blank page and the unanswered question waits again`() =
        open {
            arrive(FIRST)
            state.look()
            panel.startQuestion()
            assertNull(askedOn(panel.selected))
            assertEquals(ScratchPad.START_HEIGHT_PT, pad.question(panel.selected).heightPt)
            assertEquals(listOf(FIRST), waiting())
        }

    @Test
    fun `the answer keeps its question through a restart, Undo and Eraser`() {
        open {
            arrive(FIRST)
            state.look()
            pad.write(1)
            pad.undo(1)
            assertEquals(FIRST, askedOn(1))
            pad.redo(1)
            pad.erase(
                1,
                setOf(
                    pad
                        .question(1)
                        .strokes
                        .single()
                        .id,
                ),
            )
            assertEquals(FIRST, askedOn(1))
            pad.saveNow()
        }
        open {
            state.look()
            assertEquals(FIRST, askedOn(1))
            assertEquals(emptyList<Long>(), waiting())
            panel.startQuestion()
            assertNull("not the erased answer's page", askedOn(panel.selected))
        }
    }

    @Test
    fun `a question left unanswered opens again after a restart, on one page`() {
        arrive(FIRST)
        repeat(2) {
            open {
                state.look()
                assertEquals(listOf(1) to FIRST, pad.ids to askedOn(1))
            }
        }
    }

    @Test
    fun `turning the screen keeps the question that was open, not the oldest one`() {
        open {
            arrive(FIRST)
            arrive(SECOND)
            state.look()
            state.openNext()
            assertEquals(SECOND, askedOn(1))
            state.look()
        }
        open(turned = true) {
            state.look()
            assertEquals(SECOND, askedOn(1))
            assertEquals(listOf(FIRST), waiting())
        }
    }

    @Test
    fun `turning the screen on a sent page doesn't jump to a question that waits`() {
        open {
            arrive(FIRST)
            arrive(SECOND)
            state.look()
            pad.write(1)
            pad.send(1, ScratchSend.SURE) {}
            state.look()
            pad.saveNow()
        }
        open(turned = true) {
            panel.selected = 1
            state.look()
            assertEquals(1, panel.selected)
            assertEquals(listOf(SECOND), waiting())
        }
    }

    @Test
    fun `its space follows a late picture until there is ink`() =
        open {
            arrive(FIRST)
            state.look()
            state.fits(FIRST, 250f)
            assertEquals(250f, panel.link?.headPt)
            pad.write(1)
            state.fits(FIRST, 400f)
            assertEquals(250f, panel.link?.headPt)
        }

    private companion object {
        const val WAIT_MS = 5_000L
        const val NOW = 1_766_400_100_000
        const val FIRST = NOW - 20_000
        const val SECOND = NOW - 10_000
    }
}
