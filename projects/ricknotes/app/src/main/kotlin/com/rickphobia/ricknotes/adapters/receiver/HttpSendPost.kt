package com.rickphobia.ricknotes.adapters.receiver

import com.rickphobia.ricknotes.core.scratch.SendPost
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.ExecutorService

/** One POST per Send, on [threads]. The caller waits [timeoutMs] in all. */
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
    ): Int = (url.openConnection() as HttpURLConnection).inTime(threads, timeoutMs) { exchange(body) }

    private fun HttpURLConnection.exchange(body: ByteArray): Int {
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
