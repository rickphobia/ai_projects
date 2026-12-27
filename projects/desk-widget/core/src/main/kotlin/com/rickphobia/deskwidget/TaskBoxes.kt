package com.rickphobia.deskwidget

internal fun autoBox(facts: Facts): Sheet {
    val auto = facts.tasks.auto
    val levels =
        auto.levels.mapNotNull { level ->
            val value = level.value ?: return@mapNotNull null
            val off = value == OFF
            Pick(
                name = level.name ?: value,
                tap = if (level.on == true) null else Tap.Send(Change.Level(value)),
                on = level.on == true,
                note = if (off) said(auto.confirm)?.text ?: "Stops chats" else null,
                sure = if (off) "Tap again: turn Auto off and stop its chats" else null,
            )
        }
    val saving =
        auto.chats.mapNotNull { chat ->
            said(line(chat.name, chat.state, chat.text))
        }
    return Sheet(
        "Auto",
        buildList {
            addAll(levels.ifEmpty { listOf(Words(NOTHING, Tone.SOFT)) })
            said(auto.spending)?.let(::add)
            if (saving.isNotEmpty()) add(Header("Chats that save"))
            addAll(saving)
        },
    )
}

internal fun waitingBox(facts: Facts): Sheet =
    Sheet("Waiting", listOf(said(facts.tasks.auto.words, Tone.PLAIN) ?: Words("The desk gives no reason.", Tone.SOFT)))

internal fun sleepBox(facts: Facts): Sheet {
    val sleep = facts.tasks.sleep
    val pausing = facts.draft.pause ?: (sleep.pause.on == true)
    val times =
        sleep.times.mapNotNull { time ->
            val value = time.value ?: return@mapNotNull null
            // Only some wake times have a pause, and the desk may allow none.
            val pause = pausing.takeIf { sleep.pause.can == true && time.pause == true }
            Pick(time.name ?: value, Tap.Send(Change.Asleep(value, pause)), on = time.on == true)
        }
    val pause =
        Pick(
            sleep.pause.name ?: "Pause",
            Tap.Write(facts.draft.copy(pause = !pausing)),
            on = pausing,
            note = "Goes with the time you tap",
        )
    return Sheet(
        if (sleep.on == true) "Asleep" else "Sleep",
        buildList {
            said(sleep.words)?.let(::add)
            if (sleep.on == true) add(Pick("I'm up", Tap.Send(Change.Awake)))
            if (times.isEmpty()) add(Words(NOTHING, Tone.SOFT)) else add(Header("Wake me at"))
            if (sleep.pause.can == true && sleep.times.any { it.pause == true }) add(pause)
            if (times.isNotEmpty()) add(Chips(times))
        },
    )
}

internal fun orderBox(facts: Facts): Sheet {
    val mine = facts.choices
    val groups = listOf(Choice("sort", "Order", facts.tasks.sort.options)) + facts.tasks.choices
    val items =
        groups.flatMap { group ->
            val key = group.key.orEmpty()
            val now = mine[key]
            val picks =
                group.options.mapNotNull { option ->
                    val value = option.value ?: return@mapNotNull null
                    // Before he chose one, the desk says which counts.
                    val on = if (now.isNullOrEmpty()) option.on == true else value == now
                    Pick(option.name ?: value, Tap.Filter(mine.with(key, value)), on, dot = option.dot)
                }
            if (now == null || picks.isEmpty()) emptyList() else listOf(Header(group.name ?: key), Chips(picks))
        }
    val clear = Pick("Clear", Tap.Filter(mine.cleared())).takeIf { mine != mine.cleared() }
    return Sheet("Order and filters", items.ifEmpty { listOf(Words(NOTHING, Tone.SOFT)) } + listOfNotNull(clear))
}
