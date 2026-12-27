package com.rickphobia.deskwidget

import kotlin.math.ceil
import kotlin.math.floor

enum class Job { RUN, BUILD, CHECK }

private const val LOW = 20

class Gauge(
    window: Window?,
    kept: Int?,
) {
    val left = window?.left?.let { floor(it).toInt() }
    val number = left?.toString() ?: UNKNOWN
    val low = left != null && left < LOW
    val time = window?.short ?: UNKNOWN
    val keep = kept?.takeIf { it > 0 }
}

class Line(
    val name: String,
    val account: Account?,
    val head: Boolean = false,
    val jobs: List<Job> = emptyList(),
    val gift: String? = null,
    val plan: String? = null,
) {
    val five = Gauge(account?.five, account?.kept?.five)
    val week = Gauge(account?.week, account?.kept?.week)
    val pale = account?.stale == true || account?.use?.on == false
    val saved = account?.saved?.takeIf { it > 0 }
}

data class Desk(
    val machine: Machine,
    val usage: String,
    val chats: String,
    val rows: List<Line>,
)

fun desk(answer: Answer): Desk =
    with(answer) {
        val assignments = mapOf(Job.RUN to jobs.run.now, Job.BUILD to jobs.build.now, Job.CHECK to jobs.check.now)
        val rows =
            buildList {
                for ((plan, group) in accounts.groupBy { it.plan }) {
                    val name = plan?.replaceFirstChar { it.uppercase() } ?: UNKNOWN
                    val roles = assignments.filterValues { it != null && it == plan }.keys.toList()
                    val gift = refill?.takeIf { plan != null && it.plan == plan }?.short
                    // Keep a separate header when a refill and jobs would crowd a single account.
                    val single =
                        group.singleOrNull()?.takeIf {
                            (it.name == null || it.name.equals(plan, true)) && (gift == null || roles.isEmpty())
                        }
                    add(Line(single?.name ?: name, single, true, roles, gift, plan))
                    if (single == null) group.forEach { add(Line(it.name ?: UNKNOWN, it)) }
                }
            }
        Desk(
            load(load.texts.firstOrNull()),
            usage.presets.firstOrNull { it.on == true }?.name ?: UNKNOWN,
            chatCount(chats),
            rows,
        )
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
)

@Suppress("MagicNumber") // Design measurements in dp. Reserve numeric columns before allocating flexible bars.
fun dimensions(
    width: Int,
    height: Int,
    font: Float,
    lines: Int,
): Dimensions {
    val inner = width - 24
    val row = ((height - 54) / lines.coerceAtLeast(1)).coerceIn(1, 44)
    val sp = minOf(13f, (inner / 21f) / font, row * .74f / font)
    val number = ceil(sp * font * 1.85f).toInt() + 2
    val time = ceil(sp * font * 3.4f).toInt() + 2
    val name = (inner * .35f).toInt()
    val bar = ((inner - name) / 2 - number - time).coerceAtLeast(1)
    return Dimensions(name, bar, number, time, row, sp, sp * font)
}
