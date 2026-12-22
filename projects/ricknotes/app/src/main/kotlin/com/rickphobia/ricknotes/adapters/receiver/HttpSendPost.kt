package com.rickphobia.ricknotes.adapters.receiver

import com.rickphobia.ricknotes.core.scratch.SendPost
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * One POST per Send. The connection's own time limits start again at every step, and finding the
 * address has none, so the request runs on [threads] while the caller waits [timeoutMs] in all.
 */
internal class HttpSendPost(
    private val threads: ExecutorService,
    private val timeoutMs: Int = ANSWER_WITHIN_MS,
) : SendPost {
    override fun post(
        address: ReceiverAddress,
        body: ByteArray,
    ): Int = postTo(URI(address.sendUrl).toURL(), body)

    internal fun postTo(
        url: URL,
        body: ByteArray,
    ): Int {
        val connection = url.openConnection() as HttpURLConnection
        val answer = threads.submit<Int> { connection.exchange(body) }
        try {
            return answer.get(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
        } catch (e: TimeoutException) {
            throw SocketTimeoutException("no answer in $timeoutMs ms").apply { initCause(e) }
        } catch (e: ExecutionException) {
            throw e.cause as? IOException ?: IOException(e.cause)
        } finally {
            // Also ends a request that ran out of time, so it can't arrive after the student was told.
            connection.disconnect()
        }
    }

    private fun HttpURLConnection.exchange(body: ByteArray): Int {
        connectTimeout = timeoutMs
        readTimeout = timeoutMs
        requestMethod = "POST"
        doOutput = true
        // A redirect would turn the POST into a GET of another page, whose 200 proves nothing.
        instanceFollowRedirects = false
        // A fixed length and a connection of its own stop Android from quietly posting twice.
        setFixedLengthStreamingMode(body.size)
        setRequestProperty("Connection", "close")
        setRequestProperty("Content-Type", "application/json")
        outputStream.use { it.write(body) }
        return responseCode
    }

    private companion object {
        const val ANSWER_WITHIN_MS = 5_000
    }
}
