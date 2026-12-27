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
    val notebook: (course: String, wanted: String?) -> String,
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
    private val show: (note: StartNote, isFinal: Boolean) -> Unit,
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
        show(StartNote(note), true)
        return false
    }

    /**
     * Starts what [wish] is for, preferring [target]'s Notebook. Its Course folder is known and nothing
     * is left to ask.
     */
    fun start(
        wish: StartWish,
        target: StartTarget = StartTarget(),
    ) {
        val address = receiver() ?: return
        if (!threads.onItsWay.compareAndSet(false, true)) return
        show(StartNote(R.string.start_sending), false)
        threads.slow.execute {
            // Whatever goes wrong, the next tap must work and the student is told.
            val note =
                runCatching { run(address, wish, target) }.getOrElse {
                    log("a Start failed", it)
                    StartNote(R.string.start_failed)
                }
            threads.onItsWay.set(false)
            show(note, true)
        }
    }

    private fun run(
        address: ReceiverAddress,
        wish: StartWish,
        target: StartTarget,
    ): StartNote {
        val notebook =
            try {
                steps.notebook(checkNotNull(wish.course), target.wanted)
            } catch (e: NotebookNotCreated) {
                // No stack trace: the cause's message may have full paths in it.
                log("no Notebook for a Start: ${e.cause?.javaClass?.simpleName}", null)
                return StartNote(R.string.start_no_notebook)
            }
        // Before the answer: a receiver that hangs must not keep the Notebook closed.
        threads.main.execute { open(notebook) }
        return when (steps.send(address, wish.start(notebook))) {
            StartAnswer.STORED -> {
                sentNote(target.named, notebook)
            }

            StartAnswer.REFUSED -> {
                StartNote(if (wish.entry != null) R.string.start_pick_refused else R.string.start_refused)
            }

            StartAnswer.NOT_REACHED -> {
                StartNote(R.string.start_not_reached)
            }

            StartAnswer.NO_ANSWER -> {
                StartNote(R.string.start_no_answer)
            }
        }
    }

    private fun sentNote(
        named: String?,
        opened: String,
    ): StartNote =
        if (matchesNamedNotebook(named, opened)) {
            StartNote(R.string.start_sent)
        } else {
            StartNote(R.string.start_sent_in, name = notebookName(opened))
        }
}
