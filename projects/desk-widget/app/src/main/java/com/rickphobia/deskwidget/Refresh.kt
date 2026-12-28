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

@Suppress("MagicNumber") // Delays in the desk reading protocol.
private val polls = listOf(5000L, 10000L, 20000L, 20000L)
private val locks = Feed.entries.associateWith { Mutex() }

fun DeskApp.schedule() {
    val manager = WorkManager.getInstance(this)
    if (widgets.placed().isEmpty()) {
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
 * desk ask the plans anew, which takes a while; without it the desk tells what it has.
 */
fun DeskApp.refresh(
    feed: Feed,
    after: Boolean = false,
    fresh: Boolean = feed == Feed.DESK,
) {
    val job =
        OneTimeWorkRequestBuilder<Refresh>()
            .setInputData(workDataOf(TARGET to feed.name, FRESH to fresh))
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
    WorkManager.getInstance(this).enqueueUniqueWork(WAKE_WORK, ExistingWorkPolicy.KEEP, job)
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
                val feeds =
                    when (rawTarget) {
                        null -> (app.widgets.placed() + Feed.NEEDS).distinct()
                        WAKE_WORK -> listOf(Feed.NEEDS, Feed.TASKS)
                        Feed.TASKS.name -> listOf(Feed.TASKS, Feed.NEEDS)
                        else -> listOf(Feed.valueOf(rawTarget))
                    }
                for (feed in feeds) {
                    val fresh = inputData.getBoolean(FRESH, false) && feed == Feed.DESK
                    locks.getValue(feed).withLock { loadFeed(feed, fresh) }
                }
                if (Feed.NEEDS in feeds) app.syncNotifications()
                Result.success()
            } catch (error: IOException) {
                Log.e(TAG, "Refresh storage failed: ${error.javaClass.simpleName}")
                Result.failure()
            }
        }

    private suspend fun loadFeed(
        feed: Feed,
        fresh: Boolean,
    ) {
        val phone = app.store.state.phone ?: return
        app.widgets.draw(feed, true)
        try {
            val deadline = SystemClock.elapsedRealtime() + TimeUnit.MINUTES.toMillis(1)
            var reading = app.load(feed, phone, fresh).answer?.reading == true
            if (!fresh) return
            for (wait in polls) {
                if (!reading || SystemClock.elapsedRealtime() + wait > deadline) break
                delay(wait)
                reading = app.load(feed, phone, false, again = true).answer?.reading == true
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
