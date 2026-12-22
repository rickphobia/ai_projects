package com.rickphobia.ricknotes.adapters.receiver

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/** Against a socket on this machine: the address setting takes only https, so the test gives the URL itself. */
class HttpSendPostTest {
    private class Request(
        val head: List<String>,
        val body: ByteArray,
    )

    private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    private val url = URI("http://localhost:${server.localPort}/send").toURL()
    private val requests = CopyOnWriteArrayList<Request>()
    private val threads = Executors.newCachedThreadPool()
    private val body = ByteArray(300_000) { it.toByte() }

    @After
    fun stop() {
        server.close()
        threads.shutdownNow()
    }

    /** Reads each request, then sends [answer], or holds the line open when it is null. */
    private fun serve(answer: String?) {
        thread(isDaemon = true) {
            while (true) {
                val socket =
                    try {
                        server.accept()
                    } catch (_: IOException) {
                        return@thread
                    }
                val input = DataInputStream(socket.getInputStream())
                val head = generateSequence { input.line() }.takeWhile { it.isNotEmpty() }.toList()
                val length = head.single { it.startsWith("Content-Length: ") }.substringAfter(": ").toInt()
                requests.add(Request(head, ByteArray(length).also(input::readFully)))
                if (answer != null) {
                    socket.getOutputStream().write("HTTP/1.1 $answer\r\nContent-Length: 0\r\n\r\n".toByteArray())
                    socket.close()
                }
            }
        }
    }

    private fun DataInputStream.line(): String =
        generateSequence { read().toChar() }.takeWhile { it != '\n' }.joinToString("").trimEnd('\r')

    private fun post(timeoutMs: Int = 5_000) = HttpSendPost(threads, timeoutMs).postTo(url, body)

    @Test
    fun `one POST carries the body as JSON`() {
        serve("201 Created")
        assertEquals(201, post())
        val request = requests.single()
        assertEquals("POST /send HTTP/1.1", request.head.first())
        assertTrue("Content-Type: application/json" in request.head)
        assertArrayEquals(body, request.body)
    }

    @Test
    fun `an error or a redirect is the answer, with no second request`() {
        serve("302 Found\r\nLocation: $url/elsewhere")
        assertEquals(302, post())
        assertEquals(1, requests.size)
    }

    @Test
    fun `a server error is reported and not retried`() {
        serve("500 Internal Server Error")
        assertEquals(500, post())
        assertEquals(1, requests.size)
    }

    @Test
    fun `no answer in time gives up without asking again`() {
        serve(answer = null)
        val start = System.nanoTime()
        assertThrows(SocketTimeoutException::class.java) { post(timeoutMs = 300) }
        assertTrue((System.nanoTime() - start) / 1_000_000 in 250..3_000)
        assertEquals(1, requests.size)
    }

    @Test
    fun `an unreachable receiver fails`() {
        server.close()
        assertThrows(IOException::class.java) { post() }
    }
}
