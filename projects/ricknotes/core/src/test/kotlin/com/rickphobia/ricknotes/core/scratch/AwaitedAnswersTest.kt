package com.rickphobia.ricknotes.core.scratch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

private const val NOW = 1_766_400_000_000
private const val MINUTE = 60_000L

class AwaitedAnswersTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Week 1.pdf").toPath() }
    private val received by lazy { ReceivedItems(temp.root.toPath().resolve("private"), pdf) }
    private val troubles = mutableListOf<Exception>()
    private var nowMs = NOW
    private lateinit var answers: AwaitedAnswers

    @Before
    fun open() {
        answers = start()
    }

    private fun start() = AwaitedAnswers(pdf, received, { nowMs }, troubles::add)

    private fun restart() {
        answers = start()
        answers.look()
    }

    private fun tap(
        kind: String,
        questionId: Int? = null,
        way: SendWay = SendWay.SENT,
        pageNumber: Int? = null,
    ): TapKey {
        nowMs++
        val tap = Awaited(kind, nowMs, questionId, pageNumber, SendWay.SENDING)
        answers.tapped(tap)
        if (way != SendWay.SENDING) answers.went(tap.key, way)
        return tap.key
    }

    private fun arrive(
        folder: String,
        name: String,
        direct: Boolean = false,
    ) {
        val root = if (direct) received.replies.parent.toFile() else File(temp.root, "Week 1.pdf.scratch")
        File(root, folder).run {
            mkdirs()
            File(this, "$name.md").writeText("words")
        }
    }

    private fun says(): Waiting? {
        answers.look()
        return answers.line()?.says
    }

    private fun shown(): TapKey? {
        answers.look()
        return answers.line()?.tap
    }

    private fun tell(
        vararg states: Pair<TapKey, TapState>,
        replies: Map<Int, Int> = emptyMap(),
    ) {
        answers.coming(replies, states.toMap())
        replies.forEach { (question, number) -> arrive("replies", "$question-$number", direct = true) }
        answers.answered(states.toMap())
    }

    @Test
    fun `it says what the app knows by itself`() {
        assertNull(says())
        val ways =
            mapOf(
                SendWay.SENDING to Waiting.SENDING,
                SendWay.SENT to Waiting.SENT,
                SendWay.BY_SYNC to Waiting.BY_SYNC,
                SendWay.TOO_BIG to Waiting.TOO_BIG,
                SendWay.SAVED to Waiting.SAVED,
                SendWay.FAILED to Waiting.NOT_SENT,
            )
        for ((way, words) in ways) {
            tap("done", 1, way)
            assertEquals(words, says())
        }
    }

    @Test
    fun `it says what the receiver tells, and ends when it has an answer or never will`() {
        val states =
            mapOf(
                TapState.RECEIVED to Waiting.SENT,
                TapState.WORKING to Waiting.WORKING,
                TapState.NO_CHAT to Waiting.NO_CHAT,
                TapState.ANSWERED to null,
                TapState.PASSED to null,
            )
        for ((state, words) in states) {
            for (kind in listOf("done", "stuck", "next", "ask")) {
                val tap = tap(kind, 1.takeIf { kind != "next" })
                tell(tap to state)
                assertEquals("$kind $state", words, says())
                answers.hide(tap)
            }
        }
    }

    @Test
    fun `no chat becomes working once one is open`() {
        val tap = tap("done", 1)
        tell(tap to TapState.NO_CHAT)
        assertEquals(Waiting.NO_CHAT, says())
        tell(tap to TapState.WORKING)
        assertEquals(Waiting.WORKING, says())
    }

    @Test
    fun `one that went by the sync has arrived once the receiver names it`() {
        val tap = tap("done", 1, SendWay.BY_SYNC)
        tell()
        assertEquals("not known there is no news", Waiting.BY_SYNC, says())
        tell(tap to TapState.RECEIVED)
        assertEquals(Waiting.SENT, says())
        restart()
        assertEquals(Waiting.SENT, says())
    }

    @Test
    fun `a tap that is missing from the list keeps its line`() {
        val tap = tap("done", 1)
        tell(tap to TapState.WORKING)
        tell()
        assertEquals(Waiting.WORKING, says())
    }

    @Test
    fun `an older receiver never has a chat at work`() {
        val tap = tap("done", 1)
        tell(tap to TapState.WORKING)
        answers.answered(null)
        assertEquals(Waiting.SENT, says())
    }

    @Test
    fun `a receiver that stops answering is out of reach after a minute, and back at its next answer`() {
        val tap = tap("done", 1)
        tell(tap to TapState.WORKING)
        answers.silent()
        assertEquals("no promise that a chat works", Waiting.SENT, says())
        nowMs += MINUTE - 1
        answers.silent()
        assertEquals(Waiting.SENT, says())
        nowMs++
        assertEquals(Waiting.UNREACHABLE, says())
        tell(tap to TapState.WORKING)
        assertEquals(Waiting.WORKING, says())
    }

    @Test
    fun `a tap that got through says the receiver is there`() {
        answers.silent()
        nowMs += MINUTE
        tap("done", 1)
        assertEquals(Waiting.SENT, says())
    }

    @Test
    fun `the time counts from the tap, and after ten minutes there is no reply, whoever works on it`() {
        val tap = tap("done", 1)
        tell(tap to TapState.WORKING)
        nowMs += MINUTE - 1
        assertEquals(0L, answers.line()?.minutes)
        nowMs += 1
        assertEquals(1L, answers.line()?.minutes)
        nowMs += 9 * MINUTE - 1
        assertEquals(Waiting.WORKING, says())
        nowMs++
        assertEquals(Waiting.NO_REPLY to 10L, answers.line()?.run { says to minutes })
        tell(tap to TapState.NO_CHAT)
        assertEquals("this tells him more", Waiting.NO_CHAT, says())
        nowMs += AwaitedAnswers.KEPT_MS
        assertNull(says())
    }

    @Test
    fun `a new Reply to the Question ends it, by the receiver or by the sync`() {
        for (direct in listOf(true, false)) {
            val question = if (direct) 1 else 2
            arrive("replies", "$question-1", direct)
            for (kind in listOf("done", "stuck", "ask")) tap(kind, question)
            arrive("replies", "9-9", direct)
            arrive("lessons", "1", direct = true)
            assertEquals("that is of another Question", Waiting.SENT, says())
            arrive("replies", "$question-2", direct)
            assertNull(says())
        }
    }

    @Test
    fun `the same Reply by the sync as well is nothing new`() {
        arrive("replies", "1-1", direct = true)
        tap("done", 1)
        arrive("replies", "1-1")
        assertEquals(Waiting.SENT, says())
    }

    @Test
    fun `a Next ends with a question or a Lesson, however far apart the clocks are`() {
        for ((folder, id) in listOf("asked" to 5_000L, "lessons" to 6_000L, "asked" to NOW * 2, "lessons" to NOW * 3)) {
            tap("next")
            arrive("replies", "1-$id".take(9))
            assertEquals("a marking is no answer to it", Waiting.SENT, says())
            arrive(folder, "$id")
            assertNull(says())
        }
    }

    @Test
    fun `a Lesson for an Ask isn't the Next's, and the other way round`() {
        val ask = tap("ask", pageNumber = 3)
        val next = tap("next")
        arrive("lessons", "10")
        assertEquals(next to 0, shown() to answers.line()?.more)
        restart()
        assertEquals("not at a later look either", next, shown())
        arrive("lessons", "20")
        assertNull(shown())

        tap("next")
        tap("next")
        val second = tap("ask", questionId = 1)
        arrive("lessons", "30")
        assertEquals("one does for both Nexts", second to 0, shown() to answers.line()?.more)
        arrive("lessons", "40")
        assertNull(shown())
        assertTrue(ask != second)
    }

    @Test
    fun `an Ask tapped away or answered still takes its own Lesson`() {
        answers.hide(tap("ask", pageNumber = 3))
        val next = tap("next")
        arrive("lessons", "10")
        assertEquals(next, shown())
        val ask = tap("ask", pageNumber = 3)
        val later = tap("next")
        arrive("asked", "15")
        tell(ask to TapState.ANSWERED)
        arrive("lessons", "20")
        assertNull("the question was for both Nexts, the state for the Ask", shown())
        assertTrue(later != next)
    }

    @Test
    fun `of several on one Question the receiver says which one a Reply answers`() {
        val done = tap("done", 1)
        val ask = tap("ask", 1)
        tell(done to TapState.WORKING, ask to TapState.RECEIVED, replies = mapOf(1 to 1))
        assertEquals(ask to 0, shown() to answers.line()?.more)
        tell(ask to TapState.RECEIVED, replies = mapOf(1 to 2))
        assertNull("alone, the Reply is its own, whatever the state says", shown())
    }

    @Test
    fun `without that, one Reply ends them all`() {
        tap("done", 1)
        tap("done", 1)
        answers.coming(mapOf(1 to 1), null)
        arrive("replies", "1-1", direct = true)
        answers.answered(null)
        assertNull(shown())

        val done = tap("done", 1)
        val ask = tap("ask", 1)
        tell(done to TapState.RECEIVED, ask to TapState.RECEIVED)
        arrive("replies", "1-2")
        assertNull("it came by the sync", shown())
    }

    @Test
    fun `the newest shows with the number of the others, and a tap away hides that one only`() {
        val done = tap("done", 1)
        val next = tap("next")
        assertEquals(next to 1, shown() to answers.line()?.more)
        answers.hide(next)
        assertEquals(done to 0, shown() to answers.line()?.more)
        restart()
        assertEquals("tapped away for good", done to 0, shown() to answers.line()?.more)
    }

    @Test
    fun `trying again takes the place of what couldn't be sent, and of nothing else`() {
        tap("done", 1, SendWay.FAILED)
        tap("done", 2, SendWay.FAILED)
        tap("next")
        assertEquals(2, answers.line()?.more)
        tap("stuck", 1)
        assertEquals(2, answers.line()?.more)
        arrive("replies", "2-1")
        answers.look()
        assertEquals("a Reply doesn't make it sent", 2, answers.line()?.more)
    }

    @Test
    fun `it is still there after a restart, and one stopped while sending is only known as saved`() {
        val tap = tap("done", 1)
        restart()
        assertEquals(tap to Waiting.SENT, answers.line()?.run { this.tap to says })
        tap("done", 1, SendWay.SENDING)
        restart()
        assertEquals(Waiting.SAVED, says())
    }

    @Test
    fun `a file that can't be read counts as empty, and is told of once`() {
        val file = received.waitingRecord.toFile().apply { parentFile?.mkdirs() }
        file.writeText("""[{"kind":"done"""")
        restart()
        assertNull(says())
        assertEquals(1, troubles.size)
        tap("done", 1)
        restart()
        assertEquals(Waiting.SENT, says())
    }

    @Test
    fun `a file that can't be written still leaves the line`() {
        received.waitingRecord.parent.toFile().run {
            parentFile?.mkdirs()
            writeText("in the way")
        }
        repeat(2) { tap("done", 1) }
        assertEquals(Waiting.SENT, says())
        assertEquals("reading it and writing it, each once", 2, troubles.size)
    }
}
