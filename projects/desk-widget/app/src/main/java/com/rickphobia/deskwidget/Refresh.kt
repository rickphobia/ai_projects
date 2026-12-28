package com.rickphobia.deskwidget

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val PERIOD = 15L
private const val PERIODIC = "desk-periodic"
private const val WAKE_WORK = "wake"
private const val TARGET = "feed"
private const val FRESH = "fresh"
private const val POLL = "poll"
private const val POLL_FIRST_MS = 5_000L
private const val POLL_SECOND_MS = 10_000L
private const val POLL_NEXT_MS = 20_000L

private val polls = listOf(POLL_FIRST_MS, POLL_SECOND_MS, POLL_NEXT_MS, POLL_NEXT_MS)
private val locks = Feed.entries.associateWith { Mutex() }

fun DeskApp.schedule() {
    val manager = WorkManager.getInstance(this)
    if (widgets.placed().isEmpty() && !notify.state.enabled) {
        manager.cancelUniqueWork(PERIODIC)
    } else {
        val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val job =
            PeriodicWorkRequestBuilder<Refresh>(
                PERIOD,
                TimeUnit.MINUTES,
            ).setInitialDelay(PERIOD, TimeUnit.MINUTES).setConstraints(network).build()
        manager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, job)
    }
}

/**
 * With [after], a running load is followed by this one, since its answer may be for the old choices. [fresh] makes the
 * desk ask the plans anew, which takes a while; [poll] re-reads `needs` while any row still says "sending".
 */
fun DeskApp.refresh(
    feed: Feed,
    after: Boolean = false,
    fresh: Boolean = feed == Feed.DESK,
    poll: Boolean = false,
) {
    val job =
        OneTimeWorkRequestBuilder<Refresh>()
            .setInputData(workDataOf(TARGET to feed.name, FRESH to fresh, POLL to poll))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
    val policy = if (after) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP
    WorkManager.getInstance(this).enqueueUniqueWork(feed.name, policy, job)
}

/** Starts one expedited unique worker for a UnifiedPush wake (content is ignored). */
fun DeskApp.wakeRefresh() {
    val job =
        OneTimeWorkRequestBuilder<Refresh>()
            .setInputData(workDataOf(TARGET to WAKE_WORK, FRESH to false))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
    WorkManager.getInstance(this).enqueueUniqueWork(WAKE_WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, job)
}

class Refresh(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val app = context.deskApp

    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            val rawTarget = inputData.getString(TARGET)
            try {
                app.syncWakeEndpoint()
                val feeds =
                    when (rawTarget) {
                        null -> (app.widgets.placed() + Feed.NEEDS).distinct()
                        WAKE_WORK -> listOf(Feed.NEEDS, Feed.TASKS)
                        Feed.TASKS.name -> listOf(Feed.TASKS, Feed.NEEDS)
                        else -> listOf(Feed.valueOf(rawTarget))
                    }
                for (feed in feeds) {
                    val fresh = inputData.getBoolean(FRESH, false) && feed == Feed.DESK
                    val poll = inputData.getBoolean(POLL, false) && feed == Feed.NEEDS
                    loadFeed(feed, fresh, poll)
                }
                if (Feed.NEEDS in feeds) app.syncNotifications()
                Result.success()
            } catch (error: IOException) {
                Log.e(TAG, "Refresh storage failed: ${error.javaClass.simpleName}")
                Result.failure()
            }
        }

    private fun hasPending(
        fresh: Boolean,
        answer: Answer?,
    ): Boolean = if (fresh) answer?.reading == true else answer?.rows?.any { it.state == "sending" } == true

    private suspend fun loadFeed(
        feed: Feed,
        fresh: Boolean,
        poll: Boolean,
    ) {
        val phone = app.store.state.phone ?: return
        app.widgets.draw(feed, true)
        try {
            val deadline = SystemClock.elapsedRealtime() + TimeUnit.MINUTES.toMillis(1)
            val lock = locks.getValue(feed)
            val first =
                if (poll) app.store.state.needs.answer else lock.withLock { app.load(feed, phone, fresh) }.answer
            if (!fresh && !poll) return
            var pending = hasPending(fresh, first)
            for (wait in polls) {
                if (!pending || SystemClock.elapsedRealtime() + wait > deadline) break
                delay(wait)
                val reply = lock.withLock { app.load(feed, phone, fresh = false, again = true) }
                if (feed == Feed.NEEDS) app.syncNotifications()
                // A failed poll keeps waiting; only an answer without a "sending" row ends needs polling.
                if (reply.answer != null || fresh) pending = hasPending(fresh, reply.answer)
            }
        } finally {
            app.widgets.draw(feed, false)
        }
    }
}

/** Asks the door and keeps the answer. One that a change has overtaken is asked for again. */
fun DeskApp.load(
    feed: Feed,
    phone: String,
    fresh: Boolean,
    again: Boolean = false,
): Reply {
    while (true) {
        val before = store.state
        if (before.phone != phone) return Reply(error = Failure.KEY)
        val call =
            when (feed) {
                Feed.DESK -> deskCall(fresh)
                Feed.TASKS -> queueCall(before.choices)
                Feed.NEEDS -> needsCall()
            }
        val reply = door.ask(call, phone)
        var kept = false
        store.update { state ->
            val next = state.read(feed, before, reply, System.currentTimeMillis(), again)
            kept = next != null
            next ?: state
        }
        if (kept) {
            widgets.draw(feed)
            return reply
        }
    }
}
