package com.rickphobia.deskwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OutcomeTest {
    private fun end(
        status: Int,
        text: String,
    ) = outcome(reply(status, text, 10))

    @Test
    fun aRefusedChangeGoesBackWithTheDesksWords() {
        for (code in listOf(400, 404, 409)) {
            assertEquals(Outcome.Back("No such card.", true), end(code, """{"time":10,"error":"No such card."}"""))
        }
        assertEquals(Outcome.Back(Failure.VALUE.words, true), end(400, """{"time":10}"""))
        assertEquals(Outcome.Back(Failure.LIMIT.words, false), end(429, """{"time":10,"error":"too many"}"""))
        assertEquals(Outcome.Back(Failure.REFUSED.words, false), end(403, """{"time":10,"error":"refused"}"""))
        assertEquals(Outcome.Back(Failure.CLOCK.words, false), end(403, """{"time":999,"error":"refused"}"""))
        assertEquals(Outcome.Back(Failure.KEY.words, false), outcome(Reply(error = Failure.KEY)))
    }

    @Test
    fun anAbsentDeskSaysTryAgain() {
        assertEquals(
            Outcome.Back("The desk is away. Try again.", false),
            end(503, """{"time":10,"error":"The desk is away."}"""),
        )
        assertEquals(
            Outcome.Back("Nothing was used. Try again in a minute.", false),
            end(503, """{"time":10,"error":"Nothing was used. Try again in a minute."}"""),
        )
    }

    @Test
    fun whatIsNotClearIsReadAgain() {
        assertEquals(Outcome.Unknown("Look first."), end(500, """{"time":10,"error":"Look first."}"""))
        assertEquals(Outcome.Unknown(Failure.UNCLEAR.words), end(200, "<html>"))
        assertEquals(Outcome.Unknown(Failure.UNCLEAR.words), end(200, """{"time":10}"""))
        assertEquals(Outcome.Unknown(Failure.NETWORK.words), outcome(Reply(error = Failure.NETWORK, clear = false)))
        assertEquals(Outcome.Unknown(Failure.UNCLEAR.words), outcome(Reply()))
        assertTrue(end(200, """{"time":10,"answer":{"text":"ok"}}""") is Outcome.Done)
    }

    @Test
    fun anErrorThatIsNotJsonIsToldByItsCode() {
        for ((code, failure) in mapOf(429 to Failure.LIMIT, 500 to Failure.UNCLEAR, 503 to Failure.AWAY)) {
            for (text in listOf("<html>busy</html>", "", "null", "[]")) {
                assertEquals(failure, reply(code, text, 10).error)
                assertEquals(Outcome.Unknown(failure.words), end(code, text))
            }
        }
        assertEquals(Failure.NETWORK, reply(502, "<html>", 10).error)
    }

    @Test
    fun aChangeLeavesOnce() {
        val started = checkNotNull(Guesses().start(Change.Preset("week")))
        assertEquals(Change.Preset("week"), started.shown)
        assertNull("one at a time", started.start(Change.Preset("5h")))
        val sending = checkNotNull(started.sending())
        assertNull("sent before", sending.sending())
        assertEquals(sending, json.decodeFromString<Guesses>(json.encodeToString(sending)))
        assertNull(sending.ended(true).pending)
        assertEquals(
            2,
            sending
                .ended(true)
                .start(Change.Awake)
                ?.pending
                ?.number,
        )
    }

    @Test
    fun aStoppedAppNeitherShowsNorSendsWhatItLeft() {
        val started = checkNotNull(Guesses().start(Change.Preset("week")))
        for (left in listOf(started, checkNotNull(started.sending()))) {
            val next = json.decodeFromString<Guesses>(json.encodeToString(left)).unsure()
            assertNull(next.shown)
            assertNull(next.sending())
            assertNotNull("read again first", next.pending)
        }
        assertEquals(Guesses(), Guesses().unsure())
    }

    @Test
    fun aRefillKeepsItsPressUntilTheAnswerIsClear() {
        var made = 0
        val id = { "press-${++made}-0123456789" }

        fun press(guesses: Guesses?) = (guesses?.pending?.change as Change.Reset).press
        val first = checkNotNull(Guesses().start(Change.Reset("one"), id))
        assertEquals("press-1-0123456789", press(first))
        val restarted = json.decodeFromString<Guesses>(json.encodeToString(first)).unsure().ended(false)
        assertEquals("press-1-0123456789", press(restarted.start(Change.Reset("one"), id)))
        assertEquals("press-2-0123456789", press(restarted.start(Change.Reset("two"), id)))
        assertEquals("press-3-0123456789", press(first.ended(true).start(Change.Reset("one"), id)))
        assertTrue(press(Guesses().start(Change.Reset("one"))).matches(Regex("[A-Za-z0-9_-]{16,64}")))
    }
}
