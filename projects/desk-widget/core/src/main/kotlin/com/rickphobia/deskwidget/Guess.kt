package com.rickphobia.deskwidget

/** This answer as it will look once [change] is made. The desk's own answer replaces it a moment later. */
fun Answer.guess(change: Change?): Answer =
    when (change) {
        is Change.Label -> labelled(change)
        is Change.Due -> dated(change)
        is Change.Move -> copy(cards = cards.moved(change))
        is Change.Level -> copy(auto = auto.at(change.level))
        is Change.Asleep -> copy(sleep = sleep.until(change))
        is Change.Awake -> copy(sleep = sleep.copy(on = false, times = sleep.times.map { it.copy(on = false) }))
        is Change.Switch -> copy(chats = chats?.map { if (it.id == change.id) it.copy(on = change.on) else it })
        is Change.Order, is Change.Effort, is Change.Defaults -> copy(roles = roles.guess(change))
        is Change.Preset, is Change.UseAll, is Change.Keep, is Change.Used -> usageGuess(change)
        is Change.Answer -> copy(rows = rows.map { if (it.id == change.id) it.copy(state = "sending") else it })
        is Change.Idea, is Change.Reset, is Change.Calm, null -> this
    }

private fun Answer.each(
    id: String,
    edit: (Card) -> Card,
) = cards.map { if (it.id == id) edit(it) else it }

private fun Answer.labelled(change: Change.Label): Answer {
    val option = choices.firstOrNull { it.key == "importance" }?.options?.firstOrNull { it.value == change.label }
    val value = change.label.takeUnless { it == NONE }.orEmpty()
    return copy(
        cards = each(change.id) { it.copy(label = value, dot = option?.dot) },
        label = if (id == change.id) value else label,
    )
}

private fun Answer.dated(change: Change.Due): Answer {
    val value = change.due.takeUnless { it == NONE }.orEmpty()
    return copy(
        cards = each(change.id) { it.copy(date = value, due = dueWords(change.due), late = false) },
        due = if (id == change.id) value else due,
    )
}

private fun List<Card>.moved(change: Change.Move): List<Card> {
    val card = firstOrNull { it.id == change.id }
    val rest = filterNot { it.id == change.id }
    val at = rest.indexOfFirst { it.id == change.other }
    if (card == null || at < 0) return this
    return rest.toMutableList().apply { add(if (change.before) at else at + 1, card) }
}

private fun Auto.at(level: String) =
    copy(on = level != OFF, level = level, levels = levels.map { it.copy(on = it.value == level) })

private fun Sleep.until(change: Change.Asleep) =
    copy(
        on = true,
        times = times.map { it.copy(on = it.value == change.until) },
        pause = if (change.pause == null) pause else pause.copy(on = change.pause),
    )

private fun Roles.guess(change: Change): Roles =
    when (change) {
        is Change.Order -> {
            row(change.role) { row ->
                val known = (row.ais + row.more).associateBy { it.ai }
                val ais = change.order.mapNotNull(known::get)
                row.copy(ais = ais, more = (row.ais + row.more).filterNot { it in ais })
            }
        }

        is Change.Effort -> {
            row(change.role) { row ->
                val edit = { ai: Ai -> if (ai.ai == change.ai) ai.copy(effort = change.effort) else ai }
                row.copy(ais = row.ais.map(edit), more = row.more.map(edit))
            }
        }

        // Which order the defaults have is known by the desk only.
        else -> {
            this
        }
    }

private fun Roles.row(
    role: String,
    edit: (Role) -> Role,
) = copy(touched = true, rows = rows.map { if (it.role == role) edit(it) else it })
