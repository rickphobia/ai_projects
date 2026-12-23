package com.rickphobia.ricknotes.start

import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.Start
import com.rickphobia.ricknotes.core.scratch.StartAnswer
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.core.studyfolder.NotebookNotCreated
import com.rickphobia.ricknotes.logging.AppLog
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

/** What a Start does off the main thread: finds or makes the [notebook] of a Course folder, and [send]s. */
internal class StartSteps(
    val notebook: (course: String) -> String,
    val send: (ReceiverAddress, Start) -> StartAnswer,
)

/**
 * The [slow] thread a Start runs on, and the [main] one that opens the Notebook. [onItsWay] is the whole
 * app's, so only one Start runs at a time.
 */
internal class StartThreads(
    val slow: Executor,
    val main: Executor,
    val onItsWay: AtomicBoolean,
)

/**
 * Starts a revise session: [open]s the course's study Notebook, then sends the Start to the [receiver].
 * One at a time, so a double tap is one Start. [show] tells how it went, from any thread; a note that is
 * not final is soon replaced.
 */
internal class SessionStart(
    private val receiver: () -> ReceiverAddress?,
    private val steps: StartSteps,
    private val threads: StartThreads,
    private val open: (notebook: String) -> Unit,
    private val show: (note: Int, isFinal: Boolean) -> Unit,
    private val log: (String, Throwable?) -> Unit = AppLog::e,
) {
    /** Whether one can be started now. If not, a note says why. */
    fun isReady(): Boolean {
        val note =
            when {
                receiver() == null -> R.string.start_no_receiver
                threads.onItsWay.get() -> R.string.start_sending
                else -> return true
            }
        show(note, true)
        return false
    }

    /** Starts for [course], to be taught what is at the tree path [about], or to carry on without it. */
    fun start(
        course: String,
        about: String?,
    ) {
        val address = receiver() ?: return
        if (!threads.onItsWay.compareAndSet(false, true)) return
        show(R.string.start_sending, false)
        threads.slow.execute {
            // Whatever goes wrong, the next tap must work and the student is told.
            val note =
                runCatching { run(address, course, about) }.getOrElse {
                    log("a Start failed", it)
                    R.string.start_failed
                }
            threads.onItsWay.set(false)
            show(note, true)
        }
    }

    private fun run(
        address: ReceiverAddress,
        course: String,
        about: String?,
    ): Int {
        val notebook =
            try {
                steps.notebook(course)
            } catch (e: NotebookNotCreated) {
                // No stack trace: the cause's message may have full paths in it.
                log("no Notebook for a Start: ${e.cause?.javaClass?.simpleName}", null)
                return R.string.start_no_notebook
            }
        // Before the answer: a receiver that hangs must not keep the Notebook closed.
        threads.main.execute { open(notebook) }
        return when (steps.send(address, Start(notebook, course, about))) {
            StartAnswer.STORED -> R.string.start_sent
            StartAnswer.REFUSED -> R.string.start_refused
            StartAnswer.NOT_REACHED -> R.string.start_not_reached
            StartAnswer.NO_ANSWER -> R.string.start_no_answer
        }
    }
}
