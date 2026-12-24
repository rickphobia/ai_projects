package com.rickphobia.ricknotes.core.scratch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private const val MINUTE = 60_000L

internal class AwaitedAnswersTest : AwaitedAnswersSetup() {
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
