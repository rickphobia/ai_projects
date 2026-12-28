package com.rickphobia.deskwidget

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.text.SpannableString
import android.text.style.UnderlineSpan
import android.widget.RemoteViews
import androidx.core.graphics.toColorInt

private const val ITEM_LIMIT = 100
private const val TEXT_LIMIT = 240

fun RemoteViews.taskList(
    app: DeskApp,
    data: Tasks,
    done: Boolean,
    header: Float,
) {
    tab(app, Tap.TODO, data.total, !done)
    tab(app, Tap.DONE, data.done, done)
    listOf(R.id.todo, R.id.done, R.id.auto, R.id.sleep, R.id.waiting).forEach { textDp(it, header) }
    control(app, R.id.idea, "New idea")
    control(app, R.id.search, "Search")
    control(app, R.id.order, "Order and filters")
    setTextViewText(R.id.auto, accent("Auto ${data.auto}", data.auto))
    setTextViewText(R.id.waiting, accent(data.waiting, data.waiting.substringAfter(' ', "")))
    setTextViewText(R.id.sleep, data.sleep)
    control(app, R.id.auto, "Auto ${data.auto}")
    control(app, R.id.waiting, data.waiting)
    control(app, R.id.sleep, data.sleep)
    show(R.id.clear, data.filtered)
    control(app, R.id.clear, "Clear order and filters", app.action(Feed.TASKS, Tap.CLEAR))
    val rows = data.rows.ifEmpty { listOf(Heading(data.empty, "")) }
    setPendingIntentTemplate(R.id.cards, app.settings(collection = true))
    setRemoteAdapter(R.id.cards, app.collection(rows))
}

private fun RemoteViews.tab(
    context: Context,
    tap: Tap,
    count: String,
    active: Boolean,
) {
    val todo = tap == Tap.TODO
    val id = if (todo) R.id.todo else R.id.done
    val text = if (todo) "$count to do" else "$count done"
    val color = if (active) Color.WHITE else soft
    val title = accent(text, count, color)
    if (active) title.setSpan(UnderlineSpan(), 0, text.length, 0)
    setTextColor(id, color)
    setTextViewText(id, title)
    control(context, id, text, context.action(Feed.TASKS, tap))
}

private fun Context.collection(rows: List<Row>): RemoteViews.RemoteCollectionItems {
    val items = RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(2)
    val shown =
        if (rows.size <= ITEM_LIMIT) {
            rows
        } else {
            val kept = rows.take(ITEM_LIMIT - 1)
            kept + Heading("${rows.size - kept.size} more on the desk", "")
        }
    shown.forEachIndexed { index, row ->
        val item =
            when (row) {
                is Heading -> {
                    RemoteViews(packageName, R.layout.heading).apply {
                        setTextViewText(R.id.heading, row.name)
                        setTextViewText(R.id.count, row.count)
                    }
                }

                is Task -> {
                    taskView(row)
                }
            }
        items.addItem(index.toLong(), item)
    }
    return items.build()
}

private fun Context.taskView(task: Task): RemoteViews =
    RemoteViews(packageName, R.layout.task).apply {
        val card = task.card
        val dot = card.dot?.takeIf { it.matches(Regex("#[0-9a-fA-F]{6}")) }
        setTextViewText(R.id.dot, if (card.label.isNullOrEmpty()) "○" else "●")
        setTextColor(R.id.dot, dot?.toColorInt() ?: soft)
        val title = card.title.orEmpty().take(TEXT_LIMIT)
        setTextViewText(R.id.title, title)
        val detail = task.detail.take(TEXT_LIMIT)
        val line = if (card.late) accent(detail, card.due.orEmpty(), red) else SpannableString(detail)
        setTextViewText(R.id.detail, line)
        setContentDescription(R.id.item, "$title $detail")
        setOnClickFillInIntent(R.id.item, Intent().putExtra("card", card.id))
    }
