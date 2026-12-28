package com.rickphobia.deskwidget

import java.time.LocalDate

private const val IDEA_LENGTH = 4000
private const val IDEA_LINES = 4
private const val CLOSED = "closed"
private const val DAYS = 7L

/** What the door takes of a typed text. */
internal fun ideaText(typed: String): String = typed.filterNot { it.isISOControl() && it !in "\n\r\t" }.trim()

internal fun ideaBox(facts: Facts): Sheet {
    val draft = facts.draft
    val text = ideaText(draft.text)
    val long = text.codePointCount(0, text.length) > IDEA_LENGTH
    val change = Change.Idea(text, draft.label, draft.due).takeIf { text.isNotEmpty() && !long && !draft.dating }
    return Sheet(
        "New idea",
        buildList {
            add(Field("What is it?", draft.text, IDEA_LINES) { draft.copy(text = it) })
            if (long) add(Words("Too long: at most $IDEA_LENGTH letters.", Tone.WARN))
            add(Header("Importance"))
            add(Chips(labels(facts.tasks, draft.label.orEmpty()) { Tap.Write(draft.copy(label = it)) }))
            add(Header("Date"))
            addAll(dates(facts, draft.due.orEmpty()) { Tap.Write(draft.copy(due = it, date = "", dating = false)) })
            add(Pick("Save", change?.let { Tap.Send(it) }))
        },
    )
}

internal fun searchBox(facts: Facts): Sheet {
    val draft = facts.draft
    val call = findCall(draft.query, draft.finished)
    val found = facts.found
    return Sheet(
        "Search",
        buildList {
            add(Field("Words", draft.query) { draft.copy(query = it) })
            add(Pick("Also finished cards", Tap.Write(draft.copy(finished = !draft.finished)), on = draft.finished))
            add(Pick("Search", call?.let { Tap.Find(it) }))
            if (found != null) {
                said(found.text)?.let(::add)
                addAll(found.cards.map(::result))
                if (found.cards.isEmpty()) add(said(found.empty) ?: Words(NOTHING, Tone.SOFT))
            }
        },
    )
}

private fun result(card: Card): Pick {
    val due = card.date.orEmpty().ifEmpty { NONE }
    return Pick(
        card.title ?: UNKNOWN,
        card.id?.let { Tap.Open(Box(Kind.CARD, it)) },
        note = line(card.name, card.state, dueWords(due)),
    )
}

internal fun cardBox(
    id: String,
    facts: Facts,
): Sheet {
    val listed = facts.tasks.cards.firstOrNull { it.id == id }
    val card = facts.card
    val done =
        facts.tasks.finished.cards
            .firstOrNull { it.id == id }
    val closed = card?.state == CLOSED || (listed == null && done != null)
    val name = card?.name ?: (listed ?: done)?.let { it.name ?: it.meta }
    val title = card?.title ?: (listed ?: done)?.title
    return Sheet(
        line(name, card?.state).ifEmpty { "Card" },
        buildList {
            add(Words(title ?: UNKNOWN))
            said(card?.about)?.let(::add)
            said(card?.files)?.let { add(it.copy(text = "Works on: ${it.text}")) }
            if (!closed && (card != null || listed != null)) addAll(edits(id, listed, facts))
            add(Pick("Open the desk's page", Tap.Page, note = "Needs your private network"))
        },
    )
}

private fun edits(
    id: String,
    listed: Card?,
    facts: Facts,
): List<Item> {
    // The list has the guess and the newest answer; a card found by a search may not be in it.
    val label = listed?.label ?: facts.card?.label.orEmpty()
    val due = listed?.date ?: facts.card?.due.orEmpty()
    return listOf(
        Header("Importance"),
        Chips(labels(facts.tasks, label) { Tap.Send(Change.Label(id, it)) }),
        Header("Date"),
    ) + dates(facts, due) { Tap.Send(Change.Due(id, it)) } + moves(id, facts.tasks)
}

private val labelNames =
    linkedMapOf("important" to "Important", "normal" to "Normal", "extra" to "Extra", "open" to "Open", NONE to "None")

/** The labels, under the desk's own names and colours where it sent them. */
private fun labels(
    answer: Answer,
    now: String,
    tap: (String) -> Tap,
): List<Pick> {
    val options = answer.choices.firstOrNull { it.key == "importance" }?.options
    val sent = options.orEmpty().associateBy { it.value }
    return labelNames.map { (value, name) ->
        val option = sent[value]
        val on = value == now.ifEmpty { NONE }
        Pick(option?.name ?: name, tap(value).unless(on), on, dot = option?.dot)
    }
}

/** What already is so isn't sent again. */
private fun Tap.unless(on: Boolean): Tap? = takeUnless { on && it is Tap.Send }

private fun dates(
    facts: Facts,
    now: String,
    tap: (String) -> Tap,
): List<Item> {
    val today: LocalDate = facts.now.toLocalDate()
    val draft = facts.draft
    val known =
        listOf(
            NONE to "None",
            today.toString() to "Today",
            today.plusDays(1).toString() to "Tomorrow",
            today.plusDays(DAYS).toString() to "In a week",
        )
    val value = now.ifEmpty { NONE }
    val other = known.none { it.first == value }
    val picks = known.map { (day, name) -> Pick(name, tap(day).unless(day == value), day == value) }
    val another =
        Pick(
            if (other) dueWords(value).removePrefix("due ") else "Another",
            Tap.Write(draft.copy(dating = !draft.dating)),
            on = other || draft.dating,
        )
    if (!draft.dating) return listOf(Chips(picks + another))
    return listOf(
        Chips(picks + another),
        Field("31 Jan or 2027-01-31", draft.date) { draft.copy(date = it) },
        Pick("Use this date", typedDate(draft.date, today)?.let(tap)),
    )
}

private fun moves(
    id: String,
    answer: Answer,
): List<Item> {
    // The cards a chat is on stand in a group of their own.
    val ids = answer.cards.filter { it.part != 0 }.mapNotNull { it.id }
    val at = ids.indexOf(id)
    if (at < 0 || answer.sort.moves != true) {
        return listOf(Words("To move it, set the order to your own.", Tone.SOFT)).filter { at >= 0 }
    }
    val first = ids.first().takeIf { at > 0 }?.let { Tap.Send(Change.Move(id, it, before = true)) }
    val before = ids.getOrNull(at - 1)?.let { Tap.Send(Change.Move(id, it, before = true)) }
    val after = ids.getOrNull(at + 1)?.let { Tap.Send(Change.Move(id, it, before = false)) }
    return listOf(Header("Place"), Chips(listOf(Pick("Top", first), Pick("Up", before), Pick("Down", after))))
}
