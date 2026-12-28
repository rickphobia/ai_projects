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
private const val ROW_VIEW_TYPES = 3

fun RemoteViews.taskList(
    app: DeskApp,
    data: Tasks,
    done: Boolean,
    header: Float,
    cards: List<Card> = emptyList(),
) {
    tab(app, WidgetTap.TODO, data.total, !done)
    tab(app, WidgetTap.DONE, data.done, done)
    listOf(R.id.todo, R.id.done, R.id.auto, R.id.sleep, R.id.waiting, R.id.clear).forEach { textDp(it, header) }
    control(R.id.idea, "New idea", app.box(Box(Kind.IDEA)))
    control(R.id.search, "Search", app.box(Box(Kind.SEARCH)))
    control(R.id.order, "Order and filters", app.box(Box(Kind.ORDER)))
    setTextViewText(R.id.auto, accent("Auto ${data.auto}", data.auto))
    setTextViewText(R.id.waiting, accent(data.waiting, data.waiting.substringAfter(' ', "")))
    val sleep = if (data.asleep) "Asleep" else "Sleep"
    setTextViewText(R.id.sleep, sleep)
    setTextColor(R.id.sleep, if (data.asleep) dark else soft)
    setInt(R.id.sleep, "setBackgroundResource", if (data.asleep) R.drawable.asleep else 0)
    control(R.id.auto, "Auto ${data.auto}", app.box(Box(Kind.AUTO)))
    control(R.id.waiting, data.waiting, app.box(Box(Kind.WAITING)))
    control(R.id.sleep, sleep, app.box(Box(Kind.SLEEP)))
    show(R.id.clear, data.filtered)
    control(R.id.clear, "Clear order and filters", app.action(Feed.TASKS, WidgetTap.CLEAR))
    val rows = data.rows.ifEmpty { listOf(Heading(data.empty, "")) }
    // No KIND extra on the template so each row can open either a card or a Needs you box.
    setPendingIntentTemplate(R.id.cards, app.box(null))
    setRemoteAdapter(R.id.cards, app.collection(rows, header, cards))
}

private fun RemoteViews.tab(
    context: Context,
    tap: WidgetTap,
    count: String,
    active: Boolean,
) {
    val todo = tap == WidgetTap.TODO
    val id = if (todo) R.id.todo else R.id.done
    val text = if (todo) "$count to do" else "$count done"
    val color = if (active) Color.WHITE else soft
    val title = accent(text, count, color)
    if (active) title.setSpan(UnderlineSpan(), 0, text.length, 0)
    setTextColor(id, color)
    setTextViewText(id, title)
    control(id, text, context.action(Feed.TASKS, tap))
}

private fun Context.collection(
    rows: List<Row>,
    header: Float,
    cards: List<Card>,
): RemoteViews.RemoteCollectionItems {
    val items = RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(ROW_VIEW_TYPES)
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
                        textDp(R.id.heading, header)
                        textDp(R.id.count, header)
                    }
                }

                is Task -> {
                    taskView(row, header)
                }

                is NeedRow -> {
                    needView(row, header, cards)
                }
            }
        items.addItem(index.toLong(), item)
    }
    return items.build()
}

// The sizes of a row beside the header's 13.
private const val DOT = 16 / 13f
private const val TITLE = 15 / 13f
private const val DETAIL = 12 / 13f

private fun Context.taskView(
    task: Task,
    header: Float,
): RemoteViews =
    RemoteViews(packageName, R.layout.task).apply {
        val card = task.card
        textDp(R.id.dot, header * DOT)
        textDp(R.id.title, header * TITLE)
        textDp(R.id.detail, header * DETAIL)
        val dot = card.dot?.takeIf { it.matches(Regex("#[0-9a-fA-F]{6}")) }
        setTextViewText(R.id.dot, if (card.label.isNullOrEmpty()) "○" else "●")
        setTextColor(R.id.dot, dot?.toColorInt() ?: soft)
        val title = card.title.orEmpty().take(TEXT_LIMIT)
        setTextViewText(R.id.title, title)
        val detail = task.detail.take(TEXT_LIMIT)
        val line = if (card.late) accent(detail, card.due.orEmpty(), red) else SpannableString(detail)
        setTextViewText(R.id.detail, line)
        setContentDescription(R.id.item, "$title $detail")
        setOnClickFillInIntent(R.id.item, Intent().putExtra(KIND, Kind.CARD.name).putExtra(OF, card.id))
    }

private fun Context.needView(
    row: NeedRow,
    header: Float,
    cards: List<Card>,
): RemoteViews =
    RemoteViews(packageName, R.layout.need).apply {
        val need = row.need
        textDp(R.id.dot, header * DOT)
        textDp(R.id.title, header * TITLE)
        textDp(R.id.detail, header * DETAIL)
        setTextViewText(R.id.dot, "●")
        setTextColor(R.id.dot, orange)
        val title = need.title.ifBlank { need.card.ifBlank { "Needs you" } }.take(TEXT_LIMIT)
        setTextViewText(R.id.title, title)
        val detail = row.detail.take(TEXT_LIMIT)
        val word = row.highlight
        val text = if (word != null) accent(detail, word, orange) else SpannableString(detail)
        setTextViewText(R.id.detail, text)
        setContentDescription(R.id.body, "$title $detail")
        setOnClickFillInIntent(R.id.body, Intent().putExtra(KIND, Kind.NEEDS.name).putExtra(OF, need.id))
        val target = jump(need, cards)
        show(R.id.jump, target != null)
        if (target != null) {
            val fill =
                if (target is Jump.Card) {
                    Intent().putExtra(KIND, Kind.CARD.name).putExtra(OF, target.id)
                } else {
                    Intent().putExtra(KIND, Kind.NEEDS.name).putExtra(OF, need.id).putExtra(JUMP, true)
                }
            val label = if (target is Jump.Card) "Open card" else "Open the chat"
            setContentDescription(R.id.jump, label)
            setOnClickFillInIntent(R.id.jump, fill)
        }
    }
