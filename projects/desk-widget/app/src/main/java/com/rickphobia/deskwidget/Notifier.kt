package com.rickphobia.deskwidget

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.launch
import java.io.IOException

private const val ANOTHER_CHANGE = "Another change is still on its way. Try again."
private const val SAVE_FAILED = "Couldn't save it on this phone. Check its storage."

fun Context.canPostNotifications(): Boolean {
    val permission =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val manager = getSystemService(NotificationManager::class.java)
    return permission && manager?.areNotificationsEnabled() == true
}

fun DeskApp.syncNotifications() {
    val manager = getSystemService(NotificationManager::class.java) ?: return
    val needs = store.state.needs.answer ?: return
    if (notify.state.enabled && canPostNotifications()) {
        var diff: NotifyDiff? = null
        notify.update { current ->
            if (current.enabled) diffNotifications(needs, current).also { diff = it }.state else current
        }
        val applied = diff
        if (applied != null) {
            applied.cancel.forEach { manager.cancel(it.tag, notificationId(it.id)) }
            applied.show.forEach { postSafely(manager, it.tag, notificationId(it.id), buildNotification(it)) }
        }
    }
}

fun DeskApp.clearAllNotifications() {
    val manager = getSystemService(NotificationManager::class.java) ?: return
    val current = notify.state
    current.activeNeeds.forEach { manager.cancel(NEED_TAG, notificationId(it)) }
    current.activeNews.forEach { manager.cancel(NEWS_TAG, notificationId(it)) }
}

private fun DeskApp.showSendingNotification(needId: String) {
    val manager = getSystemService(NotificationManager::class.java) ?: return
    if (!canPostNotifications()) return
    val title =
        store.state.needs.answer
            ?.rows
            ?.firstOrNull { it.id == needId }
            ?.title
            ?.ifBlank { "Needs you" }
            ?: "Needs you"
    postSafely(manager, NEED_TAG, notificationId(needId), buildSendingNotification(needId, title))
}

/** Restores a notification after a quick-answer failure, or cancels it if the row is gone. Returns true if restored. */
fun DeskApp.restoreNotification(
    needId: String,
    reason: String,
): Boolean {
    val manager = getSystemService(NotificationManager::class.java) ?: return false
    val row =
        store.state.needs.answer
            ?.rows
            ?.firstOrNull { it.id == needId }
    return when {
        row == null -> {
            manager.cancel(NEED_TAG, notificationId(needId))
            notify.update { it.copy(activeNeeds = it.activeNeeds - needId) }
            false
        }

        row.state == "sending" || !canPostNotifications() -> {
            false
        }

        else -> {
            val card = restoredNotification(row, reason)
            notify.update { it.copy(seenNeeds = it.seenNeeds + needId, activeNeeds = it.activeNeeds + needId) }
            postSafely(manager, NEED_TAG, notificationId(needId), buildNotification(card, onlyAlertOnce = true))
            true
        }
    }
}

/** Updates notifications after a failed answer change: restores if open, cancels if gone, then refreshes or syncs. */
fun DeskApp.settleFailedAnswer(
    needId: String,
    undoable: Boolean,
    reason: String,
    afterRead: Boolean,
) {
    if (!undoable) {
        val row =
            store.state.needs.answer
                ?.rows
                ?.firstOrNull { it.id == needId }
        if (shouldRestoreNotification(row, afterRead)) restoreNotification(needId, reason)
    }
    if (afterRead) syncNotifications() else refresh(Feed.NEEDS, after = true)
}

private fun postSafely(
    manager: NotificationManager,
    tag: String,
    id: Int,
    notification: Notification,
) {
    try {
        manager.notify(tag, id, notification)
    } catch (error: SecurityException) {
        Log.w(TAG, "Notification refused: ${error.javaClass.simpleName}")
    }
}

class NotifyActionReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val needId = intent.getStringExtra(EXTRA_NEED_ID)?.takeIf(String::isNotBlank)
        val pickIndex = intent.getIntExtra(EXTRA_PICK_INDEX, -1)
        if (intent.action != ACTION_ANSWER || needId == null || pickIndex < 0) return
        val pending = goAsync()
        val app = context.deskApp
        app.background.launch {
            try {
                app.showSendingNotification(needId)
                val body = needAnswerJson(listOf(NeedReply.Picks(listOf(pickIndex))))
                if (!app.change(Change.Answer(needId, body, undoable = false))) {
                    if (!app.restoreNotification(needId, ANOTHER_CHANGE)) {
                        Handler(Looper.getMainLooper()).post {
                            Toast.makeText(app, ANOTHER_CHANGE, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            } catch (error: IOException) {
                Log.e(TAG, "Notification action failed: ${error.javaClass.simpleName}")
                app.restoreNotification(needId, SAVE_FAILED)
            } finally {
                pending.finish()
            }
        }
    }
}
