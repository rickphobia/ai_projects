package com.rickphobia.deskwidget

import android.appwidget.AppWidgetManager
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.os.BundleCompat

@Suppress("MagicNumber")
val soft = 0xFFA5B1C5.toInt()

@Suppress("MagicNumber")
val teal = 0xFF5EEAD4.toInt()

@Suppress("MagicNumber")
val orange = 0xFFFDBA74.toInt()
val dark = 0xFF121828.toInt()

@Suppress("MagicNumber")
val red = 0xFFFCA5A5.toInt()

fun RemoteViews.show(
    id: Int,
    visible: Boolean,
) = setViewVisibility(id, if (visible) View.VISIBLE else View.GONE)

// The launcher may reapply a cached view after a font change. Keep the scaled text
// and the fixed-width columns in the same units until we measure both again.
fun RemoteViews.textDp(
    id: Int,
    dp: Float,
) = setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, dp)

fun RemoteViews.width(
    id: Int,
    dp: Int,
) = setViewLayoutWidth(id, dp.toFloat(), TypedValue.COMPLEX_UNIT_DIP)

fun accent(
    text: String,
    value: String,
    color: Int = teal,
): SpannableString =
    SpannableString(text).apply {
        val start = text.indexOf(value)
        if (start >= 0 && value.isNotEmpty()) {
            setSpan(ForegroundColorSpan(color), start, start + value.length, 0)
            setSpan(StyleSpan(Typeface.BOLD), start, start + value.length, 0)
        }
    }

val widgetFeeds = listOf(Feed.TASKS, Feed.DESK)

class Widgets(
    private val app: DeskApp,
) {
    private val manager = AppWidgetManager.getInstance(app)
    private val loading = mutableSetOf<Feed>()

    fun placed() = widgetFeeds.filter { manager.getAppWidgetIds(app.component(it)).isNotEmpty() }

    @Synchronized
    fun draw(
        feed: Feed,
        busy: Boolean? = null,
    ) {
        if (busy == true) loading.add(feed)
        if (busy == false) loading.remove(feed)
        if (feed == Feed.NEEDS) return draw(Feed.TASKS)
        for (id in manager.getAppWidgetIds(app.component(feed))) {
            val options = manager.getAppWidgetOptions(id)
            val sizes = sizes(options)
            // A single flexible list avoids parceling each task once per orientation.
            val views =
                if (feed == Feed.TASKS || sizes.size == 1) {
                    render(feed, sizes.minBy { it.width })
                } else {
                    RemoteViews(sizes.associateWith { render(feed, it) })
                }
            manager.updateAppWidget(id, views)
        }
    }

    @Suppress("MagicNumber")
    private fun sizes(options: Bundle): List<SizeF> {
        val sizes =
            BundleCompat.getParcelableArrayList(
                options,
                AppWidgetManager.OPTION_APPWIDGET_SIZES,
                SizeF::class.java,
            )
        val known = sizes.orEmpty().filter { it.width > 0 && it.height > 0 }
        // Some launchers send no size, or 0, until the first resize.
        return known.distinct().take(4).ifEmpty {
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 369
            val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 302
            listOf(SizeF(width.toFloat(), height.toFloat()))
        }
    }

    @Suppress("MagicNumber")
    private fun render(
        feed: Feed,
        bounds: SizeF,
    ): RemoteViews {
        val state = app.store.state
        val snapshot = state[feed]
        val font = app.resources.configuration.fontScale
        val header = minOf(13f * font, (bounds.width.toInt().coerceAtLeast(300) - 24) / 24f)
        val view = RemoteViews(app.packageName, if (feed == Feed.TASKS) R.layout.tasks else R.layout.desk)
        val radius = app.resources.getDimension(android.R.dimen.system_app_widget_background_radius)
        val density = app.resources.displayMetrics.density
        view.setViewOutlinePreferredRadius(
            android.R.id.background,
            maxOf(26f, radius / density),
            TypedValue.COMPLEX_UNIT_DIP,
        )
        val (message, tap) =
            when {
                state.phone == null -> "Tap to pair" to app.settings()
                snapshot.error == Failure.REFUSED -> "This phone isn't let in. Tap to see why." to app.settings()
                snapshot.error == Failure.KEY && snapshot.answer == null -> Failure.KEY.words to app.settings()
                else -> snapshot.neverLoaded to app.action(feed, WidgetTap.REFRESH)
            }
        view.show(R.id.message, message != null)
        view.show(R.id.content, message == null)
        if (message != null) {
            view.setTextViewText(R.id.message, message)
            view.textDp(R.id.message, header)
            view.control(R.id.message, message, tap)
            return view
        }
        val width = bounds.width.toInt().coerceAtLeast(300)
        view.age(feed, snapshot, header)
        val shown = app.guesses.state.shown
        val answer = (snapshot.answer ?: Answer()).guess(shown)
        if (feed == Feed.TASKS) {
            val needs = state.needs.answer?.guess(shown)
            view.taskList(app, tasks(answer, state.choices.done, needs), state.choices.done, header, answer.cards)
        } else {
            val model = desk(answer, System.currentTimeMillis() / 1000)
            val size = dimensions(width, bounds.height.toInt(), font, model.rows.size, model.letters)
            view.accounts(app, model, size, header)
        }
        return view
    }

    @Suppress("MagicNumber")
    private fun RemoteViews.age(
        feed: Feed,
        snapshot: Snapshot,
        header: Float,
    ) {
        val elapsed = snapshot.loaded?.let { (System.currentTimeMillis() - it).coerceAtLeast(0) }
        show(R.id.age, elapsed != null)
        setChronometer(R.id.age, SystemClock.elapsedRealtime() - (elapsed ?: 0), null, elapsed != null)
        textDp(R.id.age, header * .82f)
        textDp(R.id.refresh, header * 18 / 13)
        val tint = if (snapshot.error == null) soft else orange
        setTextColor(R.id.age, tint)
        setTextColor(R.id.refresh, tint)
        setTextViewText(R.id.refresh, if (feed in loading) "…" else "↻")
        val description = snapshot.error?.words ?: if (feed in loading) "Refreshing" else "Refresh"
        control(R.id.reload, "$description ${feed.label}", app.action(feed, WidgetTap.REFRESH))
    }
}
