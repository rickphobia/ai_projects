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

enum class Tap { TODO, DONE, CLEAR, REFRESH }

fun Context.action(
    feed: Feed,
    tap: Tap,
): PendingIntent =
    PendingIntent.getBroadcast(
        this,
        tap.ordinal,
        Intent(tap.name).setComponent(component(feed)),
        PendingIntent.FLAG_IMMUTABLE,
    )

fun Context.settings(collection: Boolean = false): PendingIntent {
    val flag = if (collection) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE
    return PendingIntent.getActivity(this, flag, Intent(this, Settings::class.java), flag)
}

fun RemoteViews.control(
    context: Context,
    id: Int,
    description: String,
    intent: PendingIntent = context.settings(),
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
        val tap = Tap.entries.find { it.name == intent.action }
        if (tap == null) {
            super.onReceive(context, intent)
        } else {
            runAsync(context) {
                when (tap) {
                    Tap.REFRESH -> {
                        refresh(feed)
                    }

                    Tap.CLEAR -> {
                        store.update { it.copy(choices = Choices(done = it.choices.done)) }
                        refresh(feed, after = true)
                    }

                    Tap.TODO, Tap.DONE -> {
                        store.update { it.copy(choices = it.choices.copy(done = tap == Tap.DONE)) }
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
