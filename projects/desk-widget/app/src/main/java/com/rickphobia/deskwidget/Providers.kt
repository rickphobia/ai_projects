package com.rickphobia.deskwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.RemoteViews
import kotlinx.coroutines.launch
import java.io.IOException

class TasksProvider : Provider(Feed.TASKS)

class DeskProvider : Provider(Feed.DESK)

fun Context.component(feed: Feed) =
    ComponentName(this, if (feed == Feed.TASKS) TasksProvider::class.java else DeskProvider::class.java)

enum class WidgetTap { TODO, DONE, CLEAR, REFRESH }

fun Context.action(
    feed: Feed,
    tap: WidgetTap,
): PendingIntent =
    PendingIntent.getBroadcast(
        this,
        tap.ordinal,
        Intent(tap.name).setComponent(component(feed)),
        PendingIntent.FLAG_IMMUTABLE,
    )

fun Context.settings(): PendingIntent =
    PendingIntent.getActivity(this, 0, Intent(this, Settings::class.java), PendingIntent.FLAG_IMMUTABLE)

/**
 * Opens [box] beside the tapped place. The launcher adds that place, and the card of a row, when it sends the intent,
 * and Android drops both from an immutable one. The intent names its activity, so nobody can point it elsewhere.
 */
fun Context.box(box: Box?): PendingIntent {
    val id = box?.let { "${it.kind}/${it.of}" } ?: "list"
    val intent =
        Intent(this, BoxActivity::class.java)
            .setIdentifier(id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    if (box != null) intent.putExtra(KIND, box.kind.name)
    // Left out for the rows of the list: each row brings its own.
    if (box != null && box.of.isNotEmpty()) intent.putExtra(OF, box.of)
    return PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

fun RemoteViews.control(
    id: Int,
    description: String,
    intent: PendingIntent,
) {
    setContentDescription(id, description)
    setOnClickPendingIntent(id, intent)
}

abstract class Provider(
    private val feed: Feed,
) : AppWidgetProvider() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val tap = WidgetTap.entries.find { it.name == intent.action }
        if (tap == null) {
            super.onReceive(context, intent)
        } else {
            runAsync(context) {
                when (tap) {
                    WidgetTap.REFRESH -> {
                        refresh(feed)
                    }

                    WidgetTap.CLEAR -> {
                        store.update { it.copy(choices = it.choices.cleared()) }
                        refresh(feed, after = true)
                    }

                    WidgetTap.TODO, WidgetTap.DONE -> {
                        store.update { it.copy(choices = it.choices.copy(done = tap == WidgetTap.DONE)) }
                        widgets.draw(feed)
                    }
                }
            }
        }
    }

    override fun onUpdate(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
    ) = runAsync(context) {
        schedule()
        widgets.draw(feed)
        if (store.state.phone != null) refresh(feed)
    }

    override fun onDisabled(context: Context) = context.deskApp.schedule()

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        options: Bundle,
    ) = runAsync(context) { widgets.draw(feed) }

    private fun runAsync(
        context: Context,
        work: DeskApp.() -> Unit,
    ) {
        val pending = goAsync()
        context.deskApp.background.launch {
            try {
                context.deskApp.work()
            } catch (error: IOException) {
                Log.e(TAG, "Widget storage failed: ${error.javaClass.simpleName}")
            } finally {
                pending.finish()
            }
        }
    }
}
