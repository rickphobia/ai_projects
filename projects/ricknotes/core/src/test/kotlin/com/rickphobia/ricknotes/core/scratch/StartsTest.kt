package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class StartsTest {
    private object Settings : SettingsSource, SettingsStore {
        val stored = mutableMapOf<String, String>()

        override fun read(key: String): String? = stored[key]

        override fun write(
            key: String,
            value: String,
        ) {
            stored[key] = value
        }
    }

    private val address = checkNotNull(ReceiverAddress.parse("https://example.test"))
    private val carryOn = Start("y1s1/circuit/Study notes.pdf", "y1s1/circuit")
    private val bodies = mutableListOf<String>()
    private val log = mutableListOf<String>()
    private var now = 1_700_000_000_123

    init {
        Settings.stored.clear()
    }

    /** Made anew each time, as after a restart of the app. */
    private fun send(
        start: Start = carryOn,
        answer: () -> Int = { 200 },
    ): StartAnswer =
        Starts(Settings, { _, body ->
            bodies.add(body.decodeToString())
            answer()
        }, { now }, log::add).send(address, start)

    private fun fail(error: IOException): Int = throw error

    private fun lost(): Int = fail(SocketTimeoutException("example.test"))

    private fun timestamps() =
        bodies.map {
            Json
                .parseToJsonElement(it)
                .jsonObject
                .getValue("timestamp")
                .jsonPrimitive.long - 1_700_000_000_123
        }

    @Test
    fun `a Start carries what the contract names and nothing else`() {
        send()
        send(carryOn.copy(about = "y1s1/circuit/week1/lec 1.pdf"))
        val bare =
            """{"v":1,"document":"y1s1/circuit/Study notes.pdf","kind":"start","timestamp":1700000000123,""" +
                """"course":"y1s1/circuit"}"""
        assertEquals(listOf(bare, bare.dropLast(1) + ""","about":"y1s1/circuit/week1/lec 1.pdf"}"""), bodies)
    }

    @Test
    fun `a pick, typed words and a course said by hand go along`() {
        send(carryOn.copy(pick = "due-7", courseId = "EEE105"))
        send(carryOn.copy(words = "phasors, \"slowly\""))
        val others = setOf("v", "document", "kind", "timestamp", "course")
        val fields = bodies.map { JsonObject(Json.parseToJsonElement(it).jsonObject - others).toString() }
        val expected = listOf("""{"pick":"due-7","courseId":"EEE105"}""", """{"words":"phasors, \"slowly\""}""")
        assertEquals(expected, fields)
    }

    @Test
    fun `only a stored Start tells its timestamp`() {
        val told = mutableListOf<Long>()
        val starts = { status: Int -> Starts(Settings, { _, _ -> status }, { now }, log::add) }
        starts(400).send(address, carryOn, told::add)
        starts(200).send(address, carryOn, told::add)
        assertEquals(listOf(now), told)
    }

    @Test
    fun `after a lost answer the same Start keeps its timestamp for 10 minutes, also after a restart`() {
        assertEquals(StartAnswer.NO_ANSWER, send { lost() })
        now += Starts.SAME_FOR_MS - 1
        assertEquals(StartAnswer.NO_ANSWER, send { lost() })
        now += 1
        assertEquals(StartAnswer.STORED, send())
        assertEquals(listOf(0L, 0L, Starts.SAME_FOR_MS), timestamps())
    }

    @Test
    fun `another Start has its own timestamp`() {
        send { lost() }
        now += 1
        send(carryOn.copy(about = "y1s1/circuit/week1")) { lost() }
        now += 1
        send(carryOn.copy(document = "y1s1/circuit/Notes.pdf"))
        assertEquals(listOf(0L, 1L, 2L), timestamps())
    }

    @Test
    fun `any answer ends it, a refusal too`() {
        for ((status, answer) in listOf(
            200 to StartAnswer.STORED,
            204 to StartAnswer.STORED,
            302 to StartAnswer.REFUSED,
            400 to StartAnswer.REFUSED,
            500 to StartAnswer.REFUSED,
        )) {
            send { lost() }
            assertEquals("$status", answer, send { status })
            now += 1
        }
        assertEquals("a pair for each", listOf(0L, 0L, 1L, 1L, 2L, 2L, 3L, 3L, 4L, 4L), timestamps())
    }

    @Test
    fun `only a Start that never got there says nothing was started`() {
        assertEquals(StartAnswer.NOT_REACHED, send { fail(UnknownHostException("example.test")) })
        assertEquals("nor did the first", StartAnswer.NOT_REACHED, send { fail(ConnectException("example.test")) })
        assertEquals(StartAnswer.NO_ANSWER, send { lost() })
        assertEquals("the one before may have", StartAnswer.NO_ANSWER, send { fail(ConnectException("example.test")) })
        val other = carryOn.copy(about = "y1s1/circuit/a.pdf")
        assertEquals("cut off midway", StartAnswer.NO_ANSWER, send(other) { fail(IOException("example.test")) })
        assertFalse(log.any { "example" in it || "circuit" in it })
    }

    @Test
    fun `a clock set back or a broken record means a new Start`() {
        send { lost() }
        now -= 5
        send { lost() }
        Settings.stored.replaceAll { _, _ -> "{broken" }
        now += 1
        send()
        assertEquals(listOf(0L, -5L, -4L), timestamps())
    }
}
