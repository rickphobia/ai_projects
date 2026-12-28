package com.rickphobia.deskwidget

private const val HOT_CPU = 75

data class Machine(
    val builders: String?,
    val cpu: Int?,
    val memory: String?,
    val hot: Boolean,
)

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
