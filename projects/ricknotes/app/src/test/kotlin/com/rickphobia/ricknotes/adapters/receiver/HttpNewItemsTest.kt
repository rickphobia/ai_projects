package com.rickphobia.ricknotes.adapters.receiver

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class HttpNewItemsTest {
    private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    private val url = URI("http://localhost:${server.localPort}/new?document=y1s1%2FCh%203.pdf&since=7").toURL()
    private val requests = CopyOnWriteArrayList<String>()
    private val threads = Executors.newCachedThreadPool()
    private val body = ByteArray(200_000) { it.toByte() }

    @After
    fun stop() {
        server.close()
        threads.shutdownNow()
    }

    /** Answers one request with [status] and [body], or holds the line open when [status] is null. */
    private fun serve(status: String?) {
        thread(isDaemon = true) {
            val socket = server.accept()
            requests.add(socket.getInputStream().bufferedReader().readLine())
            if (status == null) return@thread
            val out = socket.getOutputStream()
            runCatching {
                out.write("HTTP/1.1 $status\r\nContent-Length: ${body.size}\r\n\r\n".toByteArray())
                out.write(body)
                socket.close()
            }
        }
    }

    private fun get(
        timeoutMs: Int = 5_000,
        maxBytes: Int = 1_000_000,
    ) = HttpNewItems(threads, timeoutMs, maxBytes).getFrom(url)

    @Test
    fun `the answer comes back whole and the path stays encoded`() {
        serve("200 OK")
        val answer = get()
        assertEquals(200, answer.status)
        assertArrayEquals(body, answer.body)
        assertEquals(listOf("GET /new?document=y1s1%2FCh%203.pdf&since=7 HTTP/1.1"), requests.toList())
    }

    @Test
    fun `an error or a redirect is only its status`() {
        serve("302 Found\r\nLocation: http://localhost:${server.localPort}/elsewhere")
        val answer = get()
        assertEquals(302, answer.status)
        assertEquals(0, answer.body.size)
        assertEquals(1, requests.size)
    }

    @Test
    fun `an answer over the limit is refused`() {
        serve("200 OK")
        assertThrows(IOException::class.java) { get(maxBytes = 100_000) }
    }

    @Test
    fun `no answer in time gives up`() {
        serve(status = null)
        val start = System.nanoTime()
        assertThrows(SocketTimeoutException::class.java) { get(timeoutMs = 300) }
        assertTrue((System.nanoTime() - start) / 1_000_000 in 250..3_000)
    }
}
