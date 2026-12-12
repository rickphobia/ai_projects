package com.rickphobia.ricknotes.ink

import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.core.session.Scheduled
import com.rickphobia.ricknotes.logging.AppLog
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The [Clock] Document sessions save with: wall-clock time, and one background thread for the
 * whole app that runs every save and retry, so disk work never holds up the pen and a retry can
 * outlive its screen. It lives as long as the app.
 */
internal object SaveThread : Clock {
    private val executor = Executors.newSingleThreadScheduledExecutor { Thread(it, "ink-save") }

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

    private fun logged(task: () -> Unit): Runnable =
        reportingFailures(task, AppLog::e) { error ->
            Thread.currentThread().let { it.uncaughtExceptionHandler.uncaughtException(it, error) }
        }
}

/**
 * Runs [task], sending anything it throws to [log] and then to [crash] (the crash recorder).
 * A scheduled executor keeps a task's throwable inside its Future, which nobody reads, so a bug in
 * saving would vanish; and an Error such as OutOfMemoryError must be reported too.
 */
@Suppress("TooGenericExceptionCaught")
internal fun reportingFailures(
    task: () -> Unit,
    log: (String, Throwable) -> Unit,
    crash: (Throwable) -> Unit,
): Runnable =
    Runnable {
        try {
            task()
        } catch (e: Throwable) {
            log("ink save thread task failed", e)
            crash(e)
        }
    }
