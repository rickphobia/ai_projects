package com.rickphobia.ricknotes.adapters.receiver

import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Runs [exchange] on this connection for [timeoutMs] in all. The connection's own time limits start
 * again at every step, and finding the address has none, so it runs on [threads] while the caller waits.
 */
internal fun <T> HttpURLConnection.inTime(
    threads: ExecutorService,
    timeoutMs: Int,
    exchange: HttpURLConnection.() -> T,
): T {
    connectTimeout = timeoutMs
    readTimeout = timeoutMs
    val answer = threads.submit<Result<T>> { runCatching { exchange() } }
    try {
        return answer.get(timeoutMs.toLong(), TimeUnit.MILLISECONDS).getOrThrow()
    } catch (e: TimeoutException) {
        throw SocketTimeoutException("no answer in $timeoutMs ms").apply { initCause(e) }
    } finally {
        // Also ends a request that ran out of time, so it can't arrive after the student was told.
        disconnect()
    }
}
