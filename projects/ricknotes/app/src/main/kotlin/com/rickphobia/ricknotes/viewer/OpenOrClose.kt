package com.rickphobia.ricknotes.viewer

import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.CoroutineContext

/**
 * Runs [open] on [io] and hands what it opened to [deliver]. If this is cancelled before [deliver]
 * ran (a Tab closed while its Document was still opening), closes what [open] opened, since no
 * screen got it to close it later. What [deliver] got is never closed here: the screen that
 * received it closes it when it leaves.
 */
internal suspend fun <T : Any> openOrClose(
    io: CoroutineContext,
    open: () -> T,
    deliver: (T) -> Unit,
    close: (T) -> Unit,
) {
    // Set inside the [io] block: withContext drops the result when cancelled while [open] runs.
    val opened = AtomicReference<T?>(null)
    var delivered = false
    try {
        deliver(withContext(io) { open().also(opened::set) })
        delivered = true
    } finally {
        if (!delivered) opened.get()?.let(close)
    }
}
