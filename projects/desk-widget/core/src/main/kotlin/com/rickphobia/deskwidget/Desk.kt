package com.rickphobia.deskwidget

import kotlin.math.ceil
import kotlin.math.floor

enum class Job { RUN, BUILD, CHECK }

private const val LOW = 20

class Gauge(
    window: Window?,
    kept: Int?,
    now: Long,
) {
    val left = window?.left?.let { floor(it).toInt() }
    val number = left?.toString() ?: UNKNOWN
    val low = left != null && left < LOW
    val time = window?.resets?.let { remaining(it - now) } ?: window?.short ?: UNKNOWN
    val keep = kept?.takeIf { it > 0 }
}

class Line(
    val name: String,
    val account: Account?,
    val jobs: List<Job> = emptyList(),
    val gift: String? = null,
    val plan: String? = null,
    now: Long = 0,
) {
    /** A plan's first line: only that one names its plan. */
    val head = plan != null
    val five = Gauge(account?.five, account?.kept?.five, now)
    val week = Gauge(account?.week, account?.kept?.week, now)
    val pale = account?.stale == true || account?.use?.on == false
    val saved = account?.saved?.takeIf { it > 0 }
}

/** Time left as `5d21h`, `3h05m` or `12m`, never longer than its column. */
@Suppress("MagicNumber") // Minutes, hours and days.
fun remaining(seconds: Long): String {
    val minutes = seconds / 60
    val hours = minutes / 60
    return when {
        minutes < 1 -> "now"
        hours < 1 -> "${minutes}m"
        hours < 10 -> "${hours}h${(minutes % 60).toString().padStart(2, '0')}m"
        hours < 24 -> "${hours}h"
        else -> "${hours / 24}d${hours % 24}h"
    }
}

data class Desk(
    val machine: Machine,
    val usage: String,
    val chats: String,
    val rows: List<Line>,
) {
    /** The most job icons that share a line with an account's name and bars. */
    val crowded get() = rows.filter { it.account != null }.maxOfOrNull { it.jobs.size } ?: 0
}

fun desk(
    answer: Answer,
    now: Long = 0,
): Desk =
    with(answer) {
        val assignments = mapOf(Job.RUN to jobs.run.now, Job.BUILD to jobs.build.now, Job.CHECK to jobs.check.now)
        val rows =
            buildList {
                for ((plan, group) in accounts.groupBy { it.plan }) {
                    val name = plan?.replaceFirstChar { it.uppercase() } ?: UNKNOWN
                    val roles = assignments.filterValues { it != null && it == plan }.keys.toList()
                    val gift = refill?.takeIf { plan != null && it.plan == plan }?.short
                    val single = group.singleOrNull()?.takeIf { it.sharesHead(gift != null, roles.isNotEmpty()) }
                    add(Line(single?.name ?: name, single, roles, gift, plan.orEmpty(), now))
                    val unnamed = if (group.size == 1) name else UNKNOWN
                    if (single == null) group.forEach { add(Line(it.name ?: unnamed, it, now = now)) }
                }
            }
        Desk(
            load(load.texts.firstOrNull()),
            usage.presets.firstOrNull { it.on == true }?.name ?: UNKNOWN,
            chatCount(chats),
            rows,
        )
    }

/** A plan's only account is its head line too, unless a refill or a saved one leaves its bars or name no room. */
private fun Account.sharesHead(
    refill: Boolean,
    jobs: Boolean,
): Boolean {
    val saves = (saved ?: 0) > 0
    return !refill && !(saves && jobs) && (name == null || name.equals(plan, true))
}

private fun chatCount(chats: List<Option>?): String {
    if (chats == null) return UNKNOWN
    val enabled = if (chats.any { it.on == null }) UNKNOWN else chats.count { it.on == true }.toString()
    return "$enabled/${chats.size}"
}

data class Dimensions(
    val name: Int,
    val bar: Int,
    val number: Int,
    val time: Int,
    val row: Int,
    val sp: Float,
    val textDp: Float,
    val icon: Int,
)

@Suppress("MagicNumber") // Design measurements in dp. Reserve numeric columns before allocating flexible bars.
fun dimensions(
    width: Int,
    height: Int,
    font: Float,
    lines: Int,
    jobs: Int = 0,
): Dimensions {
    val inner = width - 24
    val row = ((height - 54) / lines.coerceAtLeast(1)).coerceIn(1, 44)
    val sp = minOf(13f, (inner / 21f) / font, row * .74f / font)
    val number = ceil(sp * font * 1.85f).toInt() + 2
    val time = ceil(sp * font * 3.4f).toInt() + 2
    // A short plan name and its job icons fit before the bars, which give up the room for it.
    val widest = inner - 2 * (number + time + 16)
    val icon = if (jobs == 0) 26 else ((widest - ceil(sp * font * 3.7f).toInt()) / jobs - 2).coerceIn(14, 24)
    val wanted = if (jobs == 0) 0 else ceil(sp * font * 3.7f).toInt() + jobs * (icon + 2)
    val name = maxOf((inner * .35f).toInt(), wanted).coerceAtMost(widest)
    val bar = ((inner - name) / 2 - number - time).coerceAtLeast(1)
    return Dimensions(name, bar, number, time, row, sp, sp * font, icon)
}
