package com.rickphobia.deskwidget

import java.util.Locale

private const val HOT_CPU = 75

data class Machine(
    val builders: String?,
    val cpu: Int?,
    val memory: String?,
    val hot: Boolean,
    val busy: Boolean? = null,
    val top: List<TopProcess> = emptyList(),
)

/** Reads structured load fields when the desk sends them, falling back to parsing today's texts. */
fun load(data: Load): Machine {
    val fallback = load(data.texts.firstOrNull())
    val builders =
        if (data.builders != null && data.most != null) "${data.builders} of ${data.most}" else fallback.builders
    val cpu = data.cpu?.toInt() ?: fallback.cpu
    val memory =
        if (data.used != null && data.total != null) {
            "${formatOneDecimal(data.used)} of ${formatOneDecimal(data.total)} GB"
        } else {
            fallback.memory
        }
    val hot = data.busy ?: fallback.hot
    return Machine(builders, cpu, memory, hot, data.busy, data.top.orEmpty())
}

fun load(line: String?): Machine {
    val text = line.orEmpty()
    val builders = Regex("""(\d+) of (\d+) builders""").find(text)?.destructured
    val cpu =
        Regex("""CPU (\d+)%""")
            .find(text)
            ?.groupValues
            ?.get(1)
            ?.toIntOrNull()
    val memory = Regex("""memory (\d+(?:\.\d+)? of \d+(?:\.\d+)? GB)""").find(text)?.groupValues?.get(1)
    val full = builders?.let { (used, limit) -> used.toBigInteger() >= limit.toBigInteger() } == true
    return Machine(builders?.let { (used, limit) -> "$used of $limit" }, cpu, memory, full || (cpu ?: 0) >= HOT_CPU)
}

internal fun formatOneDecimal(value: Double): String = String.format(Locale.US, "%.1f", value)

internal fun formatCores(cores: Double?): String? {
    if (cores == null) return null
    val number = if (cores % 1.0 == 0.0) cores.toInt().toString() else formatOneDecimal(cores)
    return if (cores == 1.0) "$number core" else "$number cores"
}
