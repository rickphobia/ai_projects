package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.logging.AppLog
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * The [Clock] Document sessions save with: wall-clock time, and one background thread for the
 * whole app that runs every save and retry, so disk work never holds up the pen and a retry can
 * outlive its screen. It lives as long as the app.
 */
internal object SaveThread : Clock {
    private val executor = ScheduledThreadPoolExecutor(1) { Thread(it, "ink-save") }

    override fun nowMs(): Long = System.currentTimeMillis()

    override fun schedule(
        delayMs: Long,
        task: () -> Unit,
    ): Scheduled {
        val future = executor.schedule(logged(task), delayMs, TimeUnit.MILLISECONDS)
        return Scheduled { future.cancel(false) }
    }

    fun run(task: () -> Unit) {
        executor.execute(logged(task))
    }

    /** Runs every save and retry still waiting for its time, without waiting here. */
    fun runWaitingNow() {
        // Each stays queued too, and does nothing when its time comes: a task runs only once.
        val waiting = executor.queue.toList()
        executor.execute { waiting.forEach(Runnable::run) }
    }

    private fun logged(task: () -> Unit): Runnable = reportingFailures(task, AppLog::e)
}

/**
 * Runs [task], sending anything it throws to [log] once, and never rethrows it. A scheduled
 * executor keeps a task's throwable inside its Future, which nobody reads, so a bug in saving would
 * vanish, and an Error such as OutOfMemoryError must be reported too. It is logged rather than
 * handed to the crash recorder, which would end the app and lose the ink not yet saved. The message
 * carries the whole stack trace because the shared log file keeps only the message and the error's
 * name, and that file is what the owner can send.
 */
@Suppress("TooGenericExceptionCaught")
internal fun reportingFailures(
    task: () -> Unit,
    log: (String, Throwable) -> Unit,
): Runnable =
    Runnable {
        try {
            task()
        } catch (e: Throwable) {
            log("save thread failed on ${Thread.currentThread().name}\n${e.stackTraceToString()}", e)
        }
    }
