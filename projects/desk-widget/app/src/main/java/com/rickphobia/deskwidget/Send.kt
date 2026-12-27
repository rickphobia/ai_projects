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
import kotlinx.coroutines.withContext
import java.io.IOException

private const val CHANGE = "change"
private const val STOPPED = "The app was stopped before the desk answered."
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
fun DeskApp.change(change: Change): Boolean {
    var started = false
    guesses.update { old ->
        val next = old.start(change)
        started = next != null
        next ?: old
    }
    if (started) {
        ended.value = null
        drawAll()
        sendPending()
    }
    return started
}

/** A worker does it, since Android may stop an app whose box was closed before the desk answered. */
fun DeskApp.sendPending() {
    val job =
        OneTimeWorkRequestBuilder<Send>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
    WorkManager.getInstance(this).enqueueUniqueWork(CHANGE, ExistingWorkPolicy.APPEND_OR_REPLACE, job)
}

private fun DeskApp.drawAll() = Feed.entries.forEach { widgets.draw(it) }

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
                if (pending != null && phone != null) finish(pending, phone)
                Result.success()
            } catch (error: IOException) {
                Log.e(TAG, "Change storage failed: ${error.javaClass.simpleName}")
                Result.failure()
            }
        }

    private fun finish(
        pending: Pending,
        phone: String,
    ) {
        val change = pending.change
        val result =
            if (leaves()) {
                outcome(app.door.ask(change.with(app.store.state.choices), phone))
            } else {
                Outcome.Unknown(STOPPED)
            }
        when (result) {
            is Outcome.Done -> {
                val answer = result.answer
                // The answer first: an app stopped between the two writes then only reads again.
                app.store.update {
                    if (it.phone == phone) it.changed(change, answer, System.currentTimeMillis()) else it
                }
                val words = if (change is Change.Reset) answer.text else answer.said
                end(pending, settled = true, Ending(pending.number, change, true, words))
                if (change is Change.Idea && answer.total == null) app.refresh(Feed.TASKS, after = true)
                if (change.altersDesk) app.refresh(Feed.DESK, after = true, fresh = change is Change.Reset)
            }

            is Outcome.Back -> {
                end(pending, result.settled, Ending(pending.number, change, false, result.words))
            }

            is Outcome.Unknown -> {
                val read = readAgain(pending, phone)
                val words = "${result.words} ${if (read) READ_AGAIN else NOT_READ}"
                end(pending, settled = false, Ending(pending.number, change, false, words))
            }
        }
    }

    /** Writes down that the change leaves now. False when it may have left before. */
    private fun leaves(): Boolean {
        var leaves = false
        app.guesses.update { old ->
            val next = old.sending()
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
        app.drawAll()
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
        app.drawAll()
        // With the box closed, the widget going back would be the only sign.
        if (!ending.done && app.ended.subscriptionCount.value == 0) {
            Handler(Looper.getMainLooper()).post { Toast.makeText(app, ending.words, Toast.LENGTH_LONG).show() }
        }
    }
}
