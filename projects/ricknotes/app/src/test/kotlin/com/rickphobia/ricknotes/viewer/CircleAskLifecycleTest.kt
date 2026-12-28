package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.scratch.Asks
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.core.session.SharedSessions
import com.rickphobia.ricknotes.rest.NotedBreaks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

internal class CircleAskLifecycleTest : AskedStateSetup() {
    @Test
    fun `closing the last Ask surface turns circling off, and opening a second Pane does not`() =
        open {
            val ask = CircleAsk(log = {}, later = { _, _ -> Scheduled {} })
            val first = panel.apply { onAllClosed = ask::turnOff }
            first.toggleAi()
            ask.toggle()
            // Opening a second Pane on the same Document leaves circling on in the first.
            val pdf = File(temp.root, "Week 1.pdf")
            val pads = SharedSessions<OpenPad>({ it.pad }, { save -> save() })
            val views =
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
            ScratchPanelState(pdf.path, 1, pads, first.clock, views) { _, _ -> }.onAllClosed = ask::turnOff
            assertTrue("second Pane opening does not turn circling off", ask.isActive)

            // Closing the AI panel with the pad folded leaves no Ask button.
            first.toggleAi()
            assertFalse("closing AI panel with pad folded turns circling off", ask.isActive)

            // Folding the pad with the AI panel off leaves no Ask button.
            first.open()
            ask.toggle()
            first.fold()
            assertFalse("folding pad with AI panel off turns circling off", ask.isActive)

            // Switching between page and pad beside the AI panel keeps an Ask button showing.
            first.toggleAi()
            first.open()
            ask.toggle()
            first.fold()
            assertTrue("page beside AI panel still has an Ask button", ask.isActive)

            // Closing the AI panel while the pad stays open still shows Ask under the Question.
            first.open()
            first.toggleAi()
            assertTrue("open pad still has an Ask button", ask.isActive)
        }

    @Test
    fun `onStopOrDispose settles a pending Ask, turns circling off, then settles Stop`() =
        open {
            val pdf = File(temp.root, "Week 1.pdf")
            val line = waitingFor(pdf, File(temp.root, "private")) { NOW }
            val sender = QuestionSender("Week 1.pdf", null, line) {}
            val asks = Asks(pdf.toPath(), File(temp.root, "private").toPath())
            val shelf = AskShelf(asks, { it.run() }, { byteArrayOf(1) }) { png, _ -> png }
            val asker = AskSender("Week 1.pdf", null, shelf, line) {}
            val breaks = NotedBreaks().start()
            val stop = StopState({}) { _, _ -> Scheduled {} }
            val events = mutableListOf<String>()
            val ask = CircleAsk(log = {}, later = { _, _ -> Scheduled {} }, nowMs = { NOW })
            val study = StudyTaps(StudyPlace("Week 1.pdf", pdf.path, true), panel, sender, StudyState(stop, breaks)) {}
            val sending = Sending(sender, asker, NextState(panel, sender, NextTaps()), line, study, ask)

            ask.toggle()
            ask.down(AskTarget.Question(1), PagePoint(10f, 20f))
            ask.up { _, _, _ -> { events.add("ask-sent") } }
            // Turn circling back on as if another tap happened, then stop the Pane.
            ask.toggle()
            assertTrue(ask.isActive)
            sending.onStopOrDispose()
            assertFalse("circling turns off on stop/dispose", ask.isActive)
            assertEquals(listOf("ask-sent"), events)

            stop.tap { events.add("stop-sent") }
            ask.toggle()
            ask.down(AskTarget.Question(1), PagePoint(10f, 20f))
            ask.up { _, _, _ -> { events.add("ask-second") } }
            sending.onStopOrDispose()
            assertEquals(listOf("ask-sent", "ask-second", "stop-sent"), events)
            assertFalse(ask.isActive)
        }
}
