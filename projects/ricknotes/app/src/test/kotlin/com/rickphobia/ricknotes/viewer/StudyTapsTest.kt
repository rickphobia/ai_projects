package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.scratch.Asks
import com.rickphobia.ricknotes.core.scratch.GoOn
import com.rickphobia.ricknotes.core.scratch.InstantSend
import com.rickphobia.ricknotes.core.scratch.Rest
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.scratch.SendPost
import com.rickphobia.ricknotes.core.scratch.Waiting
import com.rickphobia.ricknotes.core.scratch.hasUnsentWriting
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.rest.ChatTeller
import com.rickphobia.ricknotes.rest.NotedBreaks
import com.rickphobia.ricknotes.rest.ReceiverKinds
import com.rickphobia.ricknotes.rest.TellerThreads
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

internal class StudyTapsTest : AskedStateSetup() {
    private val sent get() = File(temp.root, "Week 1.pdf.scratch/sent")
    private val pdf get() = File(temp.root, "Week 1.pdf")
    private val address = checkNotNull(ReceiverAddress.parse("https://example.test"))
    private val line by lazy { waitingFor(pdf, File(temp.root, "private")) { NOW } }
    private val posted = mutableListOf<String>()
    private val threads = ArrayDeque<Runnable>()
    private val order = PostOrder()
    private val posts =
        InstantSend(
            SendPost { _, body ->
                posted.add(checkNotNull(Regex(""""kind":"(\w+)"""").find(body.decodeToString())).groupValues[1])
                200
            },
        ) {}
    private val told = mutableListOf<Int>()
    private val noted = NotedBreaks()
    private val breaks = noted.start()
    private var undoOver: (() -> Unit)? = null
    private val stopping =
        StopState({}) { _, task ->
            undoOver = task
            Scheduled { undoOver = null }
        }

    @Before
    fun receiverKnows() {
        ReceiverKinds.known = setOf("stop", "rest", "back")
    }

    @After
    fun forget() {
        ReceiverKinds.known = null
    }

    private fun sender() =
        QuestionSender("Week 1.pdf", InstantRoute(address, posts, threads::add, order) { byteArrayOf(1) }, line) {
            breaks.end()
        }

    private fun asker(): AskSender {
        val asks = Asks(pdf.toPath(), File(temp.root, "private").toPath())
        val shelf = AskShelf(asks, threads::add, { byteArrayOf(1) }) { png, _ -> png }
        return AskSender("Week 1.pdf", null, shelf, line) { breaks.end() }
    }

    private val circleAsk =
        CircleAsk(
            log = {},
            later = { _, _ -> Scheduled {} },
            nowMs = { NOW },
        )

    private fun Opened.taps(hasReceiver: Boolean = true) =
        StudyTaps(
            StudyPlace("Week 1.pdf", pdf.path, hasReceiver),
            panel,
            sender(),
            stopping,
            breaks,
            told::add,
            circleAsk::settle,
        )

    private fun markers() = sent.list().orEmpty().sorted()

    private fun post() {
        while (threads.isNotEmpty()) threads.removeFirst().run()
    }

    @Test
    fun `Stop sends nothing while Undo shows, and nothing at all after it`() =
        open {
            panel.open()
            pad.write(1)
            taps().stop()
            assertTrue(stopping.isStopping)
            assertTrue(markers().isEmpty())
            stopping.undo()
            assertFalse(stopping.isStopping)
            assertNull(undoOver)
            stopping.settle()
            assertTrue("too late to come back", markers().isEmpty())
        }

    @Test
    fun `after Undo the unfinished writing goes first, then the Stop, which waits for it`() =
        open {
            panel.open()
            pad.write(1)
            taps().stop()
            checkNotNull(undoOver)()
            assertEquals(listOf("1-$NOW.json", "stop-${NOW + 1}.json"), markers())
            assertTrue("\"unfinished\":true" in File(sent, "1-$NOW.json").readText())
            assertTrue("\"after\":$NOW" in File(sent, "stop-${NOW + 1}.json").readText())
            assertEquals("only the Send is on its way", 1, threads.size)
            post()
            assertEquals(listOf("done", "stop"), posted)
            assertTrue("the Question stays open", pad.hasUnsentWriting(1))
            assertEquals("stop", line.line?.tap?.kind)
        }

    @Test
    fun `leaving the app ends Undo and sends once`() =
        open {
            taps().stop()
            stopping.settle()
            stopping.settle()
            assertEquals(listOf("stop-$NOW.json"), markers())
        }

    @Test
    fun `with nothing unsent, or notes on the page only, the Stop goes alone`() {
        open {
            pad.write(1)
            panel.fold()
            taps().stop()
            stopping.settle()
            assertEquals("the Question isn't on the screen", listOf("stop-$NOW.json"), markers())
        }
        sent.deleteRecursively()
        open {
            panel.open()
            pad.write(1)
            pad.send(1, ScratchSend.SURE) {}
            taps().stop()
            stopping.settle()
            assertEquals(2, markers().size)
            assertTrue("\"after\":$NOW" in File(sent, markers().last()).readText())
        }
    }

    @Test
    fun `without the receiver's word Stop sends nothing and says why`() =
        open {
            panel.open()
            pad.write(1)
            ReceiverKinds.known = null
            taps().stop()
            ReceiverKinds.known = emptySet()
            taps().stop()
            taps(hasReceiver = false).stop()
            assertEquals(listOf(R.string.stop_no_answer, R.string.stop_unknown, R.string.stop_no_receiver), told)
            assertFalse(stopping.isStopping)
            assertTrue(markers().isEmpty())
        }

    @Test
    fun `Rest counts without the receiver's word, and says so`() =
        open {
            for (kinds in listOf(null, emptySet(), setOf("rest"))) {
                ReceiverKinds.known = kinds
                taps().rest(5)
                assertEquals(5, breaks.rest?.minutes)
            }
            taps(hasReceiver = false).rest(25)
            assertEquals(listOf(R.string.rest_no_answer, R.string.rest_unknown), told)
        }

    @Test
    fun `each other tap ends the break and its bell, running or over, with no Back`() {
        val ways =
            listOf<Pair<String, Opened.() -> Unit>>(
                "Done" to { sender().send(pad, 1, ScratchSend.SURE) },
                "Stuck" to { sender().send(pad, 1, ScratchSend.STUCK) },
                "Ask" to { asker().question(pad, pad.question(1), PageRect(10f, 10f, 80f, 80f), NOW) },
                "Next" to { sender().next(pad, null, GoOn.DIRECTLY) {} },
                "Stop" to { sender().stop(pad, null) },
            )
        for ((name, tap) in ways) {
            for (overMs in listOf(0L, 5 * 60_000L)) {
                open {
                    panel.open()
                    pad.write(1)
                    breaks.begin("Week 1.pdf", pdf.path, 5)
                    noted.nowMs += overMs
                    noted.done.clear()
                    tap()
                    assertEquals("$name, $overMs ms after the Rest", listOf("cancel"), noted.done)
                    assertNull(breaks.rest)
                }
            }
        }
    }

    @Test
    fun `a Stop during a break ends it when it goes out, and Undo leaves the countdown`() =
        open {
            breaks.begin("Week 1.pdf", pdf.path, 15)
            val rest = breaks.rest
            noted.done.clear()
            taps().stop()
            assertEquals(rest, breaks.rest)
            stopping.undo()
            assertEquals(rest, breaks.rest)
            assertTrue("the alarm is as it was", noted.done.isEmpty())
            taps().stop()
            stopping.settle()
            assertNull(breaks.rest)
            assertEquals(listOf("cancel"), noted.done)
        }

    @Test
    fun `the study chat hears of the Rest, then of the Back, and only then of the Next`() =
        open {
            val saves = TellerThreads({ it() }, threads::add, order)
            val teller = ChatTeller({ address }, posts, saves) { line }
            val rest = Rest("Week 1.pdf", pdf.path, NOW - 9, 15)
            teller.began(rest)
            val back = teller.back(rest, NOW - 1)
            sender().next(pad, null, GoOn.DIRECTLY) {}
            assertEquals(listOf("back-${NOW - 1}.json", "next-$NOW.json", "rest-${NOW - 9}.json"), markers())
            assertEquals("each waits for the one before", 1, threads.size)
            assertFalse(back.isDone)
            post()
            assertEquals(listOf("rest", "back", "next"), posted)
            assertTrue(back.isDone)
            assertEquals("the Rest waits for nothing", 1, line.line?.more)
        }

    @Test
    fun `Stop and Rest settle a pending circled Ask first`() =
        open {
            panel.open()
            pad.write(1)
            val frozen = pad.question(1)
            val box = PageRect(10f, 20f, 80f, 80f)
            circleAsk.toggle()
            circleAsk.down(AskTarget.Question(1), PagePoint(10f, 20f))
            circleAsk.up { _, _, _ -> { asker().question(pad, frozen, box, NOW - 100L) } }
            assertTrue(circleAsk.isPending)
            taps().stop()
            assertFalse("Stop settles Ask", circleAsk.isPending)
            assertEquals(listOf("1-${NOW - 100L}.json"), markers())
            stopping.undo()

            circleAsk.toggle()
            circleAsk.down(AskTarget.Question(1), PagePoint(10f, 20f))
            circleAsk.up { _, _, _ -> { asker().question(pad, frozen, box, NOW - 50L) } }
            taps().rest(5)
            assertFalse("Rest settles Ask", circleAsk.isPending)
            assertEquals(listOf("1-${NOW - 100L}.json", "1-${NOW - 50L}.json"), markers())
            assertEquals("new break stays running", 5, breaks.rest?.minutes)
        }

    @Test
    fun `a Back whose Document is gone says so and holds nothing up`() =
        open {
            val teller = ChatTeller({ address }, posts, TellerThreads({ it() }, threads::add, order)) { line }
            val back = teller.back(Rest("x.pdf", File(temp.root, "x.pdf").path, 1, 5), NOW)
            assertTrue(back.isDone)
            assertEquals("back" to Waiting.NOT_SENT, line.line?.run { tap.kind to says })
        }
}
