package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Base64

class InstantSendTest {
    private val address = checkNotNull(ReceiverAddress.parse("https://example.test"))
    private val png = byteArrayOf(1, 2, 3, -4)
    private val bodies = mutableListOf<ByteArray>()
    private val log = mutableListOf<String>()

    private fun deliver(
        choice: ScratchSend = ScratchSend.STUCK,
        picture: ByteArray? = png,
        answer: () -> Int = { 200 },
    ): Delivery {
        val sends =
            InstantSend({ to, body ->
                assertEquals(address, to)
                bodies.add(body)
                answer()
            }, log::add)
        val sent = SentQuestion(Question(3, 842.5f, emptyList()), choice, 1_700_000_000_123)
        return sends.deliver(address, "y1s1/circuit/Tutorial 3.pdf", sent) { picture }
    }

    private fun body(choice: ScratchSend): JsonObject {
        bodies.clear()
        assertEquals(Delivery.DELIVERED, deliver(choice))
        return Json.parseToJsonElement(bodies.single().decodeToString()).jsonObject
    }

    @Test
    fun `a Done carries every field of the contract`() {
        val expected =
            mapOf(
                "v" to JsonPrimitive(1),
                "document" to JsonPrimitive("y1s1/circuit/Tutorial 3.pdf"),
                "questionId" to JsonPrimitive(3),
                "questionNumber" to JsonPrimitive(3),
                "kind" to JsonPrimitive("done"),
                "confidence" to JsonPrimitive(75),
                "heightPt" to JsonPrimitive(842.5f),
                "timestamp" to JsonPrimitive(1_700_000_000_123),
                "png" to JsonPrimitive(Base64.getEncoder().encodeToString(png)),
            )
        assertEquals(expected.toString(), body(ScratchSend.FAIRLY_SURE).toMap().toString())
    }

    @Test
    fun `Skip and Stuck carry no Confidence`() {
        for ((choice, kind) in listOf(ScratchSend.SKIP to "done", ScratchSend.STUCK to "stuck")) {
            val body = body(choice)
            assertFalse("confidence" in body)
            assertEquals(JsonPrimitive(kind), body["kind"])
        }
    }

    @Test
    fun `only a 2xx answer counts and nothing is asked twice`() {
        val answers = mapOf(200 to true, 204 to true, 302 to false, 404 to false, 500 to false)
        for ((status, delivered) in answers) {
            bodies.clear()
            val expected = if (delivered) Delivery.DELIVERED else Delivery.NOT_DELIVERED
            assertEquals("$status", expected, deliver { status })
            assertEquals(1, bodies.size)
        }
    }

    @Test
    fun `no answer is not delivered, asked once and logged without its message`() {
        for (error in listOf(IOException("example.test refused"), SocketTimeoutException("example.test"))) {
            bodies.clear()
            assertEquals(Delivery.NOT_DELIVERED, deliver { throw error })
            assertEquals(1, bodies.size)
        }
        assertTrue(log.last().contains("SocketTimeoutException"))
        assertFalse(log.any { "example" in it })
    }

    @Test
    fun `a body of 10 MB is sent and one byte more is not`() {
        deliver(picture = ByteArray(0))
        val room = InstantSend.MAX_BODY_BYTES - bodies.single().size
        // Base64 writes 4 characters for every 3 bytes.
        val fits = room / 4 * 3
        bodies.clear()
        assertEquals(Delivery.DELIVERED, deliver(picture = ByteArray(fits)))
        assertTrue(bodies.single().size in InstantSend.MAX_BODY_BYTES - 3..InstantSend.MAX_BODY_BYTES)
        bodies.clear()
        assertEquals(Delivery.TOO_BIG, deliver(picture = ByteArray(fits + 1)))
        assertEquals("too tall to draw", Delivery.TOO_BIG, deliver(picture = null))
        assertEquals(0, bodies.size)
    }

    private fun next(
        next: SentSignal,
        answer: () -> Int = { 200 },
    ): Delivery =
        InstantSend({ _, body ->
            bodies.add(body)
            answer()
        }, log::add).deliver(address, "y1s1/circuit/Tutorial 3.pdf", next)

    @Test
    fun `a Next carries what the contract names and nothing else`() {
        assertEquals(Delivery.DELIVERED, next(SentSignal(NEXT, null, null, 1_700_000_000_123)))
        assertEquals(Delivery.DELIVERED, next(SentSignal(NEXT, 3, 1_700_000_000_120, 1_700_000_000_123)))
        val bare =
            """{"v":1,"document":"y1s1/circuit/Tutorial 3.pdf","kind":"next","timestamp":1700000000123}"""
        val full = bare.dropLast(1) + ""","questionId":3,"after":1700000000120}"""
        assertEquals(listOf(bare, full), bodies.map { it.decodeToString() })
    }

    @Test
    fun `a Next that is refused or unanswered is left to the sync`() {
        val next = SentSignal(NEXT, null, null, 5)
        assertEquals("an older receiver", Delivery.NOT_DELIVERED, next(next) { 400 })
        assertEquals(Delivery.NOT_DELIVERED, next(next) { throw IOException("example.test refused") })
        assertEquals("asked once each", 2, bodies.size)
        assertFalse(log.any { "example" in it })
    }
}
