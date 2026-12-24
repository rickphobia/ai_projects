package com.rickphobia.ricknotes.rest

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import com.rickphobia.ricknotes.MainActivity
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.Rest
import com.rickphobia.ricknotes.logging.AppLog

/**
 * An alarm clock's alarm, which Android never delays, and a notification that makes the tablet's alarm
 * sound. Without leave to notify, [sound] rings instead, and only while the app is on the screen.
 */
@SuppressLint("MissingPermission") // Lint knows only SCHEDULE_EXACT_ALARM. The manifest's USE_EXACT_ALARM does as well.
internal class AndroidBell(
    private val context: Context,
    private val sound: AppSound = AppSound(context),
) : Bell {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notes = context.getSystemService(NotificationManager::class.java)

    override fun set(rest: Rest) {
        // The status bar shows this one's time, and a tap there opens the app.
        val clock = AlarmManager.AlarmClockInfo(rest.endMs, open(null))
        alarms.setAlarmClock(clock, RestReceiver.alarm(context, RestReceiver.RING, rest))
    }

    override fun ring(rest: Rest) {
        val quietAt = System.currentTimeMillis() + Rest.RING_MS
        val quiet = RestReceiver.alarm(context, RestReceiver.QUIET, rest)
        alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quietAt, quiet)
        if (canNotify(context)) {
            // Insistent: over and over, until it is touched or taken away.
            notes.notify(RINGING, note(rest).build().apply { flags = flags or Notification.FLAG_INSISTENT })
        } else {
            AppLog.w("no leave to notify: a break rings only on the open app")
            sound.start()
        }
    }

    override fun show(rest: Rest) {
        sound.stop()
        notes.cancel(RINGING)
        if (canNotify(context)) {
            val silent = Notification.GROUP_ALERT_SUMMARY
            notes.notify(SHOWN, note(rest).setGroup(CHANNEL).setGroupAlertBehavior(silent).build())
        }
    }

    override fun cancel() {
        sound.stop()
        listOf(RestReceiver.RING, RestReceiver.QUIET).forEach { alarms.cancel(RestReceiver.alarm(context, it, null)) }
        listOf(RINGING, SHOWN).forEach(notes::cancel)
    }

    private fun note(rest: Rest): Notification.Builder {
        val back = Notification.Action.Builder(null, context.getString(R.string.rest_back), open(rest)).build()
        return Notification
            .Builder(context, channel(context))
            .setSmallIcon(R.drawable.ic_rest)
            .setContentTitle(context.getString(R.string.rest_over))
            .setContentText(context.getString(R.string.rest_over_minutes, rest.minutes))
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(open(null))
            .setAutoCancel(false)
            .addAction(back)
    }

    /** Opens the app, and with [back] ends that break too. */
    private fun open(back: Rest?): PendingIntent {
        val intent =
            Intent(context, MainActivity::class.java)
                .setAction(if (back == null) Intent.ACTION_MAIN else ACTION_BACK)
                .putExtra(EXTRA_REST, back?.timestamp ?: 0)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        return PendingIntent.getActivity(context, 0, intent, flags)
    }

    companion object {
        private const val CHANNEL = "rest"
        private const val RINGING = 1
        private const val SHOWN = 2
        private const val ACTION_BACK = "com.rickphobia.ricknotes.BACK_FROM_REST"
        private const val EXTRA_REST = "rest"

        /** Whether the bell can be heard with the app closed. */
        fun canNotify(context: Context): Boolean {
            val notes = context.getSystemService(NotificationManager::class.java)
            val muted = notes.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
            return notes.areNotificationsEnabled() && !muted
        }

        /** The timestamp of the break that [intent] says the student is back from, or null. */
        fun backFrom(intent: Intent): Long? = intent.takeIf { it.action == ACTION_BACK }?.getLongExtra(EXTRA_REST, 0)

        // Made again each time, which changes nothing if it is there.
        private fun channel(context: Context): String {
            val name = context.getString(R.string.rest_channel)
            val channel = NotificationChannel(CHANNEL, name, NotificationManager.IMPORTANCE_HIGH)
            channel.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), asAlarm)
            channel.enableVibration(true)
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
            return CHANNEL
        }
    }
}

/** As loud as the tablet's alarms, also while its notifications are silent. */
internal val asAlarm: AudioAttributes =
    AudioAttributes
        .Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
