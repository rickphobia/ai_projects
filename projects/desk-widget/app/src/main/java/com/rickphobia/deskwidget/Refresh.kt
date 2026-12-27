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
private const val TARGET = "feed"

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

/** With [after], a running load is followed by this one, since its answer may be for the old choices. */
fun DeskApp.refresh(
    feed: Feed,
    after: Boolean = false,
) {
    val job =
        OneTimeWorkRequestBuilder<Refresh>()
            .setInputData(workDataOf(TARGET to feed.name))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
    val policy = if (after) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP
    WorkManager.getInstance(this).enqueueUniqueWork(feed.name, policy, job)
}

class Refresh(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private val app = context.deskApp

    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            val target = inputData.getString(TARGET)?.let(Feed::valueOf)
            try {
                val feeds = if (target == null) app.widgets.placed() else listOf(target)
                for (feed in feeds) {
                    locks.getValue(feed).withLock { loadFeed(feed, target != null) }
                }
                Result.success()
            } catch (error: IOException) {
                Log.e(TAG, "Refresh storage failed: ${error.javaClass.simpleName}")
                Result.failure()
            }
        }

    private suspend fun loadFeed(
        feed: Feed,
        manual: Boolean,
    ) {
        val phone = app.store.state.phone ?: return
        val fresh = manual && feed == Feed.DESK
        app.widgets.draw(feed, true)
        try {
            val deadline = SystemClock.elapsedRealtime() + TimeUnit.MINUTES.toMillis(1)
            var reading = read(feed, phone, fresh)
            if (!fresh) return
            for (wait in polls) {
                if (!reading || SystemClock.elapsedRealtime() + wait > deadline) break
                delay(wait)
                reading = read(feed, phone, false)
            }
        } finally {
            app.widgets.draw(feed, false)
        }
    }

    private fun read(
        feed: Feed,
        phone: String,
        fresh: Boolean,
    ): Boolean {
        if (app.store.state.phone != phone) return false
        val call = if (feed == Feed.DESK) deskCall(fresh) else queueCall(app.store.state.choices)
        val reply = app.door.read(call, phone)
        app.store.update { state ->
            if (state.phone != phone) {
                state
            } else {
                state.updated(feed, state[feed].result(reply.answer, reply.error, System.currentTimeMillis()))
            }
        }
        app.widgets.draw(feed, true)
        return reply.answer?.reading == true
    }
}
