package com.rickphobia.deskwidget

private const val PERCENT = 99
private const val ORDER_LENGTH = 6
private const val ALL = "all"

internal fun cpuBox(facts: Facts): Sheet {
    val machine = load(facts.desk.load)
    val title =
        when (machine.busy) {
            true -> "The server is busy"
            false -> "All calm"
            null -> "Server"
        }
    val lines =
        listOf(
            "Builders ${machine.builders ?: UNKNOWN}",
            "CPU ${machine.cpu?.let { "$it%" } ?: UNKNOWN}",
            "Memory ${machine.memory ?: UNKNOWN}",
        )
    val items =
        buildList {
            lines.forEach { add(Words(it)) }
            if (machine.top.isNotEmpty()) {
                add(Header("Most of it:"))
                machine.top.forEach { proc ->
                    val name = proc.name?.takeIf(String::isNotBlank) ?: UNKNOWN
                    add(Words(line(name, formatCores(proc.cores))))
                }
            }
            if (machine.busy == true) {
                add(Pick("Calm it down", Tap.Send(Change.Calm)))
            }
        }
    return Sheet(title, items)
}

internal fun usageBox(facts: Facts): Sheet {
    val usage = facts.desk.usage
    val presets =
        usage.presets.mapNotNull { preset ->
            val value = preset.value ?: return@mapNotNull null
            val on = preset.on == true
            val tap = if (value == ALL) Tap.Open(Box(Kind.ALL)) else Tap.Send(Change.Preset(value)).takeUnless { on }
            Pick(preset.name ?: value, tap, on, note = if (value == ALL) "Asks which plans and until when" else null)
        }
    val keeps =
        usage.keep.flatMap { plan ->
            plan.numbers.map { keep(usage, plan.plan, it.window, it.value, "${plan.name ?: UNKNOWN}, ") }
        }
    return Sheet(
        "Usage",
        buildList {
            said(usage.words)?.let(::add)
            addAll(presets.ifEmpty { listOf(Words(NOTHING, Tone.SOFT)) })
            if (keeps.isNotEmpty()) add(Header("Kept for you"))
            addAll(keeps)
            said(usage.note)?.let(::add)
        },
    )
}

/** One kept number with its − and +. A button is missing where the desk doesn't say how far or in what steps. */
internal fun keep(
    usage: Usage,
    plan: String?,
    window: String?,
    value: Int?,
    prefix: String = "",
): Item {
    val name = mapOf(WEEK to "week", FIVE to "5 hours")[window] ?: window ?: UNKNOWN
    val tap = { next: Int ->
        if (plan == null || window == null || next == value) null else Tap.Send(Change.Keep(plan, window, next))
    }
    val step = usage.step?.takeIf { it > 0 }
    val less = if (value == null || step == null) null else tap((value - step).coerceAtLeast(0))
    val most = usage.most?.coerceAtMost(PERCENT)
    val more = if (value == null || step == null || most == null) null else tap(minOf(value + step, maxOf(most, value)))
    val shown = "$prefix$name ${value?.let { "$it%" } ?: UNKNOWN}"
    return Buttons(Pick(shown, null), listOf(Pick("−", less), Pick("+", more)))
}

internal fun chatsBox(facts: Facts): Sheet {
    val groups =
        facts.desk.chats
            .orEmpty()
            .groupBy(::company)
    val items =
        listOf("Claude", "Codex", "Gemini").flatMap { company ->
            val chats = groups[company].orEmpty()
            val rows =
                chats.map { chat ->
                    val on = chat.on
                    val tap = if (chat.id == null || on == null) null else Tap.Send(Change.Switch(chat.id, !on))
                    Pick(chat.name ?: chat.id ?: UNKNOWN, tap, on == true, note = on.word("On", "Off"))
                }
            if (rows.isEmpty()) rows else listOf(Header(company)) + rows
        }
    return Sheet("Chats", items.ifEmpty { listOf(Words(NOTHING, Tone.SOFT)) })
}

internal fun Boolean?.word(
    yes: String,
    no: String,
): String =
    when (this) {
        true -> yes
        false -> no
        null -> UNKNOWN
    }

private fun company(chat: Option): String {
    val words = "${chat.id} ${chat.name}".lowercase()
    return when {
        "codex" in words -> "Codex"
        "agy" in words || "gemini" in words -> "Gemini"
        else -> "Claude"
    }
}

private val jobRoles = mapOf(Job.RUN.name to "orch", Job.BUILD.name to "build", Job.CHECK.name to "check")

internal fun jobBox(
    job: String,
    facts: Facts,
): Sheet {
    val roles = facts.tasks.roles
    val row = roles.rows.firstOrNull { it.role != null && it.role == jobRoles[job] }
    val title = row?.name ?: job.lowercase().replaceFirstChar { it.uppercase() }
    if (row?.role == null) return Sheet(title, listOf(Words(NOTHING, Tone.SOFT)))
    val order = row.ais.mapNotNull { it.ai }
    val first = { ai: Ai -> ai.ai?.let { Change.Order(row.role, (listOf(it) + (order - it)).take(ORDER_LENGTH)) } }
    val ais =
        row.ais.flatMapIndexed { at, ai ->
            val change = first(ai)
            val up = if (at > 0 && ai.ai != null) order.swapped(order.indexOf(ai.ai)) else null
            val name = Pick("${at + 1}. ${ai.name ?: UNKNOWN}", change.takeIf { at > 0 }.send(), at == 0, ai.text)
            listOf(Buttons(name, listOf(Pick("↑", up?.let { Change.Order(row.role, it) }.send())))) +
                efforts(row.role, ai)
        }
    val more = row.more.map { Pick(it.name ?: UNKNOWN, first(it).send(), note = it.text) }
    return Sheet(
        title,
        buildList {
            addAll(listOfNotNull(said(row.about), said(row.now), said(row.next)))
            if (ais.isNotEmpty()) add(Header("Tap one to put it first"))
            addAll(ais)
            if (more.isNotEmpty()) add(Header("Could also do it"))
            addAll(more)
            if (roles.touched != false) {
                add(Pick("Back to the defaults", Tap.Send(Change.Defaults), note = "For all three jobs"))
            }
        },
    )
}

private fun Change?.send(): Tap? = this?.let { Tap.Send(it) }

private fun List<String>.swapped(at: Int): List<String> = take(at - 1) + this[at] + this[at - 1] + drop(at + 1)

private fun efforts(
    role: String,
    ai: Ai,
): List<Item> {
    if (ai.ai == null || ai.efforts.isEmpty()) return emptyList()
    val picks =
        ai.efforts.map { effort ->
            val on = effort == ai.effort
            val name = if (effort == ai.default) "$effort (default)" else effort
            Pick(name, Change.Effort(role, ai.ai, effort).takeUnless { on }.send(), on)
        }
    return listOf(Chips(picks))
}
