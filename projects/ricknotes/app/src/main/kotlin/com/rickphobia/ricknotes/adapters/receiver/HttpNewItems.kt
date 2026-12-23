package com.rickphobia.ricknotes.adapters.receiver

import com.rickphobia.ricknotes.core.scratch.NewItemsGet
import com.rickphobia.ricknotes.core.scratch.NewItemsPoll
import com.rickphobia.ricknotes.core.scratch.ReceiverAnswer
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.ExecutorService

/** One GET for what is new, on [threads]. Pictures take longer than a Send's bare answer, so it waits longer. */
internal class HttpNewItems(
    private val threads: ExecutorService,
    private val timeoutMs: Int = ANSWER_WITHIN_MS,
    private val maxBytes: Int = NewItemsPoll.MAX_ANSWER_BYTES,
) : NewItemsGet {
    override fun get(
        address: ReceiverAddress,
        document: String,
        since: Long?,
    ): ReceiverAnswer = getFrom(URI(address.newItemsUrl(document, since)).toURL())

    internal fun getFrom(url: URL): ReceiverAnswer =
        (url.openConnection() as HttpURLConnection).inTime(threads, timeoutMs) {
            // Another page's 200 is no answer from the receiver.
            instanceFollowRedirects = false
            useCaches = false
            val status = responseCode
            val isOk = status == HttpURLConnection.HTTP_OK
            ReceiverAnswer(status, if (isOk) inputStream.use(::readAtMost) else ByteArray(0))
        }

    private fun readAtMost(input: InputStream): ByteArray {
        val read = ByteArrayOutputStream()
        val part = ByteArray(PART_BYTES)
        while (true) {
            val length = input.read(part)
            if (length < 0) return read.toByteArray()
            read.write(part, 0, length)
            if (read.size() > maxBytes) throw IOException("an answer over $maxBytes bytes")
        }
    }

    private companion object {
        const val ANSWER_WITHIN_MS = 15_000
        const val PART_BYTES = 64 * 1024
    }
}
