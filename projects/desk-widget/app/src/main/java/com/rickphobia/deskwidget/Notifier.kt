package com.rickphobia.deskwidget

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.launch
import java.io.IOException

const val ACTION_ANSWER = "com.rickphobia.deskwidget.ACTION_ANSWER"
private const val EXTRA_NEED_ID = "need_id"
private const val EXTRA_PICK_INDEX = "pick_index"

fun Context.createNotificationChannels() {
    val manager = getSystemService(NotificationManager::class.java) ?: return
    val needs =
        NotificationChannel(
            NotifyChannel.NEEDS.id,
            NotifyChannel.NEEDS.label,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
    val news =
        NotificationChannel(
            NotifyChannel.NEWS.id,
            NotifyChannel.NEWS.label,
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
    val now =
        NotificationChannel(
            NotifyChannel.NOW.id,
            NotifyChannel.NOW.label,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
    manager.createNotificationChannels(listOf(needs, news, now))
}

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
    val current = notify.state
    if (!current.enabled) return
    val diff = diffNotifications(needs, current)
    notify.update { diff.state }
    diff.cancel.forEach { manager.cancel(it.tag, notificationId(it.id)) }
    if (!canPostNotifications()) return
    diff.show.forEach { postNotification(manager, it) }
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
    val builder =
        NotificationCompat
            .Builder(this, NotifyChannel.NEEDS.id)
            .setSmallIcon(R.drawable.notify)
            .setContentTitle(title)
            .setContentText(SENDING_TEXT)
            .setContentIntent(needOpenIntent(needId))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicPlaceholder(NotifyChannel.NEEDS))
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
    postSafely(manager, NEED_TAG, notificationId(needId), builder.build())
}

private fun Context.postNotification(
    manager: NotificationManager,
    card: NotifyCard,
) {
    val open = if (card.canOpenBox) needOpenIntent(card.id) else newsOpenIntent(card.id)
    val builder =
        NotificationCompat
            .Builder(this, card.channel.id)
            .setSmallIcon(R.drawable.notify)
            .setContentTitle(card.title)
            .setContentText(card.text)
            .setContentIntent(open)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicPlaceholder(card.channel))
            .setAutoCancel(true)
    card.bigText?.let { builder.setStyle(NotificationCompat.BigTextStyle().bigText(it)) }
    if (card.canOpenBox) {
        card.buttons.forEach { button ->
            builder.addAction(0, button.label, answerActionIntent(card.id, button.index))
        }
        if (card.buttons.isNotEmpty()) {
            builder.addAction(0, getString(R.string.open), open)
        }
    }
    postSafely(manager, card.tag, notificationId(card.id), builder.build())
}

private fun Context.publicPlaceholder(channel: NotifyChannel): Notification {
    val text = if (channel == NotifyChannel.NEEDS) "Waiting for you" else "New message"
    return NotificationCompat
        .Builder(this, channel.id)
        .setSmallIcon(R.drawable.notify)
        .setContentTitle(getString(R.string.app_name))
        .setContentText(text)
        .build()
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

private fun Context.needOpenIntent(needId: String): PendingIntent {
    val intent =
        Intent(this, BoxActivity::class.java)
            .setIdentifier("need/$needId")
            .putExtra(KIND, Kind.NEEDS.name)
            .putExtra(OF, needId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    return PendingIntent.getActivity(
        this,
        notificationId(needId),
        intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

private fun Context.newsOpenIntent(newsId: String): PendingIntent {
    val intent =
        Intent(this, Settings::class.java)
            .setIdentifier("news/$newsId")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return PendingIntent.getActivity(
        this,
        notificationId(newsId),
        intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

private fun Context.answerActionIntent(
    needId: String,
    pickIndex: Int,
): PendingIntent {
    val intent =
        Intent(this, NotifyActionReceiver::class.java)
            .setAction(ACTION_ANSWER)
            .setIdentifier("answer/$needId/$pickIndex")
            .putExtra(EXTRA_NEED_ID, needId)
            .putExtra(EXTRA_PICK_INDEX, pickIndex)
    return PendingIntent.getBroadcast(
        this,
        notificationId("$needId:$pickIndex"),
        intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

private fun notificationId(id: String): Int = id.hashCode() and Int.MAX_VALUE

class NotifyActionReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION_ANSWER) return
        val needId = intent.getStringExtra(EXTRA_NEED_ID)?.takeIf(String::isNotBlank) ?: return
        val pickIndex = intent.getIntExtra(EXTRA_PICK_INDEX, -1)
        if (pickIndex < 0) return
        val pending = goAsync()
        val app = context.deskApp
        app.background.launch {
            try {
                app.showSendingNotification(needId)
                val body = needAnswerJson(listOf(NeedReply.Picks(listOf(pickIndex))))
                app.change(Change.Answer(needId, body, undoable = false))
            } catch (error: IOException) {
                Log.e(TAG, "Notification action failed: ${error.javaClass.simpleName}")
            } finally {
                pending.finish()
            }
        }
    }
}
