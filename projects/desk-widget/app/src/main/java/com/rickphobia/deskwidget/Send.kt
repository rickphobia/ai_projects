package com.rickphobia.deskwidget

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException

private const val CHANGE = "change"
private const val UNDO_POLL_MS = 200L
private const val STOPPED = "The app was stopped before the desk answered."
private const val STOPPED_BEFORE_SEND = "The app was stopped before your answer was sent. Nothing was sent."
private const val READ_AGAIN = "The desk was read again: this is what it has now."
private const val NOT_READ = "It couldn't be read again, so look before you try again."

/** How a change ended. [words] are null when there is nothing to say: the box shows the change itself. */
data class Ending(
    val number: Int,
    val change: Change,
    val done: Boolean,
    val words: String?,
)

/** Shows the guess and sends the change. False while another one is on its way. Not for the main thread: it writes. */
fun DeskApp.change(
    change: Change,
    sendAt: Long? = null,
    label: String? = null,
): Boolean {
    var started = false
    guesses.update { old ->
        val next = old.start(change, sendAt = sendAt, label = label)
        started = next != null
        next ?: old
    }
    if (started) {
        ended.value = null
        widgetFeeds.forEach { widgets.draw(it) }
        sendPending()
    }
    return started
}

/** Cancels a delayed change while it has not yet been marked as sent. */
fun DeskApp.undo(number: Int): Boolean {
    var undone = false
    guesses.update { old ->
        val next = old.undo(number)
        undone = next != null
        next ?: old
    }
    if (undone) widgetFeeds.forEach { widgets.draw(it) }
    return undone
}

/** A worker does it, since Android may stop an app whose box was closed before the desk answered. */
fun DeskApp.sendPending() {
    val job =
        OneTimeWorkRequestBuilder<Send>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
    WorkManager.getInstance(this).enqueueUniqueWork(CHANGE, ExistingWorkPolicy.APPEND_OR_REPLACE, job)
}

/** Android may start this again after stopping it. The change still leaves once: [Guesses.sending] knows if it did. */
class Send(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val app = context.deskApp

    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            try {
                val pending = app.guesses.state.pending
                val phone = app.store.state.phone
                if (pending != null && pending.cancelled) {
                    end(pending, settled = false, Ending(pending.number, pending.change, false, STOPPED_BEFORE_SEND))
                } else if (pending != null && phone != null) {
                    if (waitForUndo(pending)) finish(pending, phone)
                }
                Result.success()
            } catch (error: IOException) {
                Log.e(TAG, "Change storage failed: ${error.javaClass.simpleName}")
                Result.failure()
            }
        }

    /** Waits out the Undo window, exiting early if the user undid it or the app was stopped. */
    private suspend fun waitForUndo(pending: Pending): Boolean {
        while (true) {
            val current = app.guesses.state.pending
            if (current == null || current.number != pending.number || current.cancelled) return false
            val wait = app.guesses.state.waitMs(System.currentTimeMillis())
            if (wait <= 0L) return true
            delay(minOf(wait, UNDO_POLL_MS))
        }
    }

    private fun finish(
        pending: Pending,
        phone: String,
    ) {
        val change = pending.change
        val leaves = leaves(pending.number)
        if (!leaves && app.guesses.state.pending
                ?.number != pending.number
        ) {
            return
        }
        val result =
            if (leaves) {
                outcome(app.door.ask(change.with(app.store.state.choices), phone))
            } else {
                Outcome.Unknown(STOPPED)
            }
        when (result) {
            is Outcome.Done -> {
                handleDone(pending, phone, result.answer)
            }

            is Outcome.Back -> {
                end(pending, result.settled, Ending(pending.number, change, false, result.words))
                if (change is Change.Answer) app.settleFailedAnswer(change.id, change.undoable, result.words, false)
            }

            is Outcome.Unknown -> {
                val read = readAgain(pending, phone)
                val words = "${result.words} ${if (read) READ_AGAIN else NOT_READ}"
                end(pending, settled = false, Ending(pending.number, change, false, words))
                if (change is Change.Answer) {
                    app.settleFailedAnswer(change.id, change.undoable, words, true)
                    if (read) pollIfSending(app.store.state.needs.answer)
                }
            }
        }
    }

    private fun handleDone(
        pending: Pending,
        phone: String,
        answer: Answer,
    ) {
        val change = pending.change
        // The answer first: an app stopped between the two writes then only reads again.
        app.store.update {
            if (it.phone == phone) it.changed(change, answer, System.currentTimeMillis()) else it
        }
        val words = if (change is Change.Reset || change is Change.Calm) answer.text else answer.said
        end(pending, settled = true, Ending(pending.number, change, true, words))
        if (change is Change.Idea && answer.total == null) app.refresh(Feed.TASKS, after = true)
        if (change is Change.Answer) {
            app.syncNotifications()
            pollIfSending(answer)
        }
        if (change.altersDesk) app.refresh(Feed.DESK, after = true, fresh = change is Change.Reset)
    }

    private fun pollIfSending(answer: Answer?) {
        if (answer?.rows?.any { it.state == "sending" } == true) {
            app.refresh(Feed.NEEDS, after = true, fresh = false, poll = true)
        }
    }

    /** Writes down that the change leaves now. False when it was undone or may have left before. */
    private fun leaves(number: Int): Boolean {
        var leaves = false
        val now = System.currentTimeMillis()
        app.guesses.update { old ->
            val next = if (old.pending?.number == number) old.sending(now) else null
            leaves = next != null
            next ?: old
        }
        return leaves
    }

    /** Takes the guess away and reads what the change could have altered. True when all of it was read. */
    private fun readAgain(
        pending: Pending,
        phone: String,
    ): Boolean {
        app.guesses.update { if (it.pending?.number == pending.number) it.unsure() else it }
        app.store.update { it.copy(edits = it.edits + 1) }
        widgetFeeds.forEach { app.widgets.draw(it) }
        return pending.change.feeds
            .map { app.load(it, phone, fresh = false).answer != null }
            .all { it }
    }

    private fun end(
        pending: Pending,
        settled: Boolean,
        ending: Ending,
    ) {
        app.guesses.update { if (it.pending?.number == pending.number) it.ended(settled) else it }
        app.ended.value = ending
        widgetFeeds.forEach { app.widgets.draw(it) }
        // With the box closed, the widget going back would be the only sign.
        if (!ending.done && app.ended.subscriptionCount.value == 0) {
            Handler(Looper.getMainLooper()).post { Toast.makeText(app, ending.words, Toast.LENGTH_LONG).show() }
        }
    }
}
