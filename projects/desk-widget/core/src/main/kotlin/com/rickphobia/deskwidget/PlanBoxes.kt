package com.rickphobia.deskwidget

/** "Use it all": the plans, its end and what may stop, all in sight before the two taps. */
internal fun allBox(facts: Facts): Sheet {
    val usage = facts.desk.usage
    val draft = facts.draft
    val ticks = usage.ticks.filter { it.plan != null }
    val chosen = draft.plans ?: ticks.filter { it.on == true }.mapNotNull { it.plan }
    val rows =
        ticks.map { tick ->
            val plan = tick.plan.orEmpty()
            val on = plan in chosen
            val next = ticks.mapNotNull { it.plan }.filter { if (it == plan) !on else it in chosen }
            Pick(tick.name ?: plan, Tap.Write(draft.copy(plans = next)), on, line(tick.text, tick.who))
        }
    val picked = ticks.filter { it.plan in chosen }
    val typed = typedTime(draft.time, facts.now)
    val end = draft.end ?: usage.ends.firstOrNull { it.on == true }?.value ?: usage.ends.firstOrNull()?.value
    val wrong = draft.time.isNotBlank() && typed == null
    val change = useAll(picked, typed?.toString() ?: end, facts.now.toEpochSecond()).takeUnless { wrong }
    return Sheet(
        "Use it all",
        buildList {
            addAll(rows.ifEmpty { listOf(Words(NOTHING, Tone.SOFT)) })
            add(Header("Until"))
            addAll(ends(usage, draft, end))
            add(Field("Or a time, like 18:30 or 6:30 pm", draft.time) { draft.copy(time = it) })
            val stops = picked.mapNotNull { it.stops?.takeIf(String::isNotBlank) }.distinct()
            if (stops.isNotEmpty()) add(Header("What may stop"))
            addAll(stops.map { Words(it, Tone.WARN) })
            if (picked.isNotEmpty() && change == null) add(Words(if (wrong) NO_TIME else NO_REFILL, Tone.SOFT))
            val names = picked.joinToString(", ") { it.name ?: it.plan.orEmpty() }
            add(Pick("Use it all", change?.let { Tap.Send(it) }, sure = "Tap again: use up $names"))
        },
    )
}

private fun ends(
    usage: Usage,
    draft: Draft,
    end: String?,
): List<Item> {
    val picks =
        usage.ends.filter { it.value != null }.map {
            val on = draft.time.isBlank() && it.value == end
            Pick(it.name ?: UNKNOWN, Tap.Write(draft.copy(end = it.value, time = "")), on)
        }
    return if (picks.isEmpty()) emptyList() else listOf(Chips(picks))
}

private const val NO_TIME = "That isn't a time yet."
private const val NO_REFILL = "The desk didn't say when these plans refill, so choose a time."

/** Null until plans are ticked and an end is known. The desk wants the last moment he agreed to in `by`. */
private fun useAll(
    picked: List<Tick>,
    until: String?,
    now: Long,
): Change.UseAll? {
    val refills = picked.mapNotNull { it.refills?.toLong() }.filter { it > now }
    val by = refills.maxOrNull() ?: until?.toLongOrNull()?.takeIf { it > now }
    if (picked.isEmpty() || by == null) return null
    return Change.UseAll(picked.mapNotNull { it.plan }, by, until)
}

/** How a box names an account: its plan and its ID, since two plans can have an account of the same name. */
val Account.ref: String get() = "$plan/${id ?: name}"

internal fun accountBox(
    ref: String,
    facts: Facts,
): Sheet {
    val account = facts.desk.accounts.firstOrNull { it.ref == ref }
    val usage = facts.desk.usage
    if (account == null) return Sheet("Account", listOf(Words(NOTHING, Tone.SOFT)))
    val plan = usage.keepPlan(account)
    val shared = sharedWith(account.kept.shared)
    return Sheet(
        account.name ?: UNKNOWN,
        buildList {
            add(Words(window("5 hours", account.five)))
            add(Words(window("Week", account.week)))
            if (account.stale) add(Words("An old reading.", Tone.SOFT))
            if (plan != null) {
                add(Header("Kept for you"))
                add(keep(usage, plan, WEEK, account.kept.week))
                add(keep(usage, plan, FIVE, account.kept.five))
            }
            if (plan != null && shared != null) add(Words("Shared with $shared.", Tone.SOFT))
            addAll(use(account, facts))
            addAll(saved(account))
        },
    )
}

private fun window(
    name: String,
    window: Window?,
): String {
    val left = Gauge(window, null, 0).left?.let { "$it% left" } ?: UNKNOWN
    val time = window?.long?.takeIf(String::isNotBlank) ?: window?.short?.takeIf(String::isNotBlank) ?: UNKNOWN
    return "$name: $left · $time"
}

private fun use(
    account: Account,
    facts: Facts,
): List<Item> {
    val usage = facts.desk.usage
    val own = usage.of(account)
    val on = account.use.on ?: own?.used
    val shared = sharedWith(account.use.shared)?.let { "Shared with $it" }
    val helpers =
        Pick(
            "Helpers may use it",
            own?.plan?.takeIf { on != null }?.let { Tap.Send(Change.Used(it, on != true)) },
            on == true,
            line(on.word("Yes", "No"), shared),
        )
    val plan = own?.plan
    val up =
        when {
            own?.up == true -> {
                Pick("Being used up", Tap.Send(Change.Preset("normal")), true, "Tap: all plans back to Normal")
            }

            own?.canUp == true && plan != null && usage.ticks.any { it.plan == plan } -> {
                val plans = usage.accounts.filter { it.up == true || it.plan == plan }.mapNotNull { it.plan }
                val draft = facts.draft.copy(plans = plans)
                Pick("Use it up", Tap.Open(Box(Kind.ALL), draft), note = "Asks until when")
            }

            else -> {
                null
            }
        }
    return listOfNotNull(helpers, up)
}

private val accountName = Regex("[a-z]{1,20}")

private fun saved(account: Account): List<Item> {
    val count = account.saved?.takeIf { it > 0 } ?: return emptyList()
    val name = account.id?.substringAfter(':')?.takeIf(accountName::matches)
    return listOf(
        Pick(
            "Use a saved refill",
            name?.let { Tap.Send(Change.Reset(it)) },
            note = "$count saved",
            sure = "Tap again: use 1 of $count for ${account.name ?: UNKNOWN}",
        ),
    )
}

internal fun refillBox(
    plan: String,
    facts: Facts,
): Sheet {
    val refill = facts.desk.refill?.takeIf { it.plan == plan }
    val time = refill?.long ?: refill?.short
    val words = time?.let { "${refill?.how.orEmpty()} $it".trim().replaceFirstChar(Char::uppercase) }
    return Sheet("Free refill", listOf(said(words, Tone.PLAIN) ?: Words(NOTHING, Tone.SOFT)))
}
