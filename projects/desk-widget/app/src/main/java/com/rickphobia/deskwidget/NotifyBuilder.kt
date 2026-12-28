package com.rickphobia.deskwidget

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

const val ACTION_ANSWER = "com.rickphobia.deskwidget.ACTION_ANSWER"
const val EXTRA_NEED_ID = "need_id"
const val EXTRA_PICK_INDEX = "pick_index"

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

fun Context.buildNotification(
    card: NotifyCard,
    onlyAlertOnce: Boolean = false,
): Notification {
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
            .setOnlyAlertOnce(onlyAlertOnce)
            .setAutoCancel(true)
    card.bigText?.let { builder.setStyle(NotificationCompat.BigTextStyle().bigText(it)) }
    if (card.canOpenBox) {
        card.buttons.forEach { button ->
            builder.addAction(0, button.label, answerActionIntent(card.id, button.index))
        }
        if (card.showOpenButton) {
            builder.addAction(0, getString(R.string.open), open)
        }
    }
    return builder.build()
}

fun Context.buildSendingNotification(
    needId: String,
    title: String,
): Notification =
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
        .build()

private fun Context.publicPlaceholder(channel: NotifyChannel): Notification {
    val text = if (channel == NotifyChannel.NEEDS) "Waiting for you" else "New message"
    return NotificationCompat
        .Builder(this, channel.id)
        .setSmallIcon(R.drawable.notify)
        .setContentTitle(getString(R.string.app_name))
        .setContentText(text)
        .build()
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

fun notificationId(id: String): Int = id.hashCode() and Int.MAX_VALUE
