package com.rickphobia.ricknotes.rest

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.rickphobia.ricknotes.core.scratch.Rest
import com.rickphobia.ricknotes.logging.AppLog
import java.io.File

/** Gets the alarms of a break, and hears that the tablet restarted. Android starts the app for it if need be. */
class RestReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        AppLog.start(File(context.filesDir, AppLog.FOLDER))
        val breaks = Breaks.of(context)
        val timestamp = intent.getLongExtra(EXTRA_REST, 0)
        when (intent.action) {
            RING -> breaks.rang(timestamp)
            QUIET -> breaks.quiet(timestamp)
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> breaks.restarted()
        }
    }

    companion object {
        const val RING = "com.rickphobia.ricknotes.RING"
        const val QUIET = "com.rickphobia.ricknotes.QUIET"
        private const val EXTRA_REST = "rest"

        /** The alarm [action] of [rest]. There is one of each, whichever break it is for. */
        fun alarm(
            context: Context,
            action: String,
            rest: Rest?,
        ): PendingIntent {
            val intent = Intent(context, RestReceiver::class.java).setAction(action)
            intent.putExtra(EXTRA_REST, rest?.timestamp ?: 0)
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            return PendingIntent.getBroadcast(context, 0, intent, flags)
        }
    }
}
