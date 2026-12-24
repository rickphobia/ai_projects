package com.rickphobia.ricknotes.adapters.receiver

import com.rickphobia.ricknotes.core.scratch.ReceiverAnswer
import com.rickphobia.ricknotes.core.scratch.StartsReceiver
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import java.net.URI
import java.net.URL
import java.util.concurrent.ExecutorService

/** The list of what to start, over HTTP on [threads]. The window waits for it, so not as long as for pictures. */
internal class HttpStarts(
    threads: ExecutorService,
) : StartsReceiver {
    private val list = HttpNewItems(threads, ANSWER_WITHIN_MS, MAX_LIST_BYTES)
    private val change = HttpSendPost(threads, ANSWER_WITHIN_MS)

    override fun get(address: ReceiverAddress): ReceiverAnswer = list.getFrom(address.url())

    override fun post(
        address: ReceiverAddress,
        body: ByteArray,
    ): Int = change.postTo(address.url(), body)

    private fun ReceiverAddress.url(): URL = URI(startsUrl).toURL()

    private companion object {
        const val ANSWER_WITHIN_MS = 5_000

        // Some 60 entries of a few hundred bytes each.
        const val MAX_LIST_BYTES = 1_000_000
    }
}
