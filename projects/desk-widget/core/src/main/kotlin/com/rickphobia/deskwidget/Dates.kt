package com.rickphobia.deskwidget

import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.time.temporal.ChronoField
import java.util.Locale

private val dayWords = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

/** Written as the desk writes it, only until its own words arrive. */
internal fun dueWords(due: String): String =
    try {
        if (due == NONE) "" else "due ${LocalDate.parse(due).format(dayWords)}"
    } catch (_: DateTimeException) {
        "due $due"
    }

/** The door takes dates of this century only. */
private const val CENTURY = "20"

/** A typed date, "2027-01-31" or "31 Jan": the day the door takes, or null. Without a year it is the next such day. */
fun typedDate(
    text: String,
    today: LocalDate,
): String? {
    val words = text.trim().replace(Regex("""\s+"""), " ")
    val full = parsed { LocalDate.parse(words) } ?: parsed { LocalDate.parse(words, day("d MMM uuuu", null)) }
    val date =
        full ?: parsed { LocalDate.parse(words, day("d MMM", today.year)) }?.let {
            if (it.isBefore(today)) parsed { LocalDate.parse(words, day("d MMM", today.year + 1)) } else it
        }
    return date?.toString()?.takeIf { it.startsWith(CENTURY) }
}

private fun day(
    pattern: String,
    year: Int?,
): DateTimeFormatter =
    DateTimeFormatterBuilder()
        .parseCaseInsensitive()
        .appendPattern(pattern)
        .apply { if (year != null) parseDefaulting(ChronoField.YEAR, year.toLong()) }
        .toFormatter(Locale.ENGLISH)
        // Otherwise "31 Feb" would quietly be the 28th.
        .withResolverStyle(ResolverStyle.STRICT)

private val clock = Regex("""(\d{1,2})(?:[:.](\d{2}))?\s*(am|pm)?""", RegexOption.IGNORE_CASE)
private const val NOON = 12

/** A typed time, "18:30" or "6:30 pm": the seconds of the next such moment, or null. */
fun typedTime(
    text: String,
    now: ZonedDateTime,
): Long? {
    val time = clock.matchEntire(text.trim())?.destructured?.let { (hour, minute, half) -> time(hour, minute, half) }
    return time?.let {
        val today = now.with(it)
        (if (today.isAfter(now)) today else now.plusDays(1).with(it)).toEpochSecond()
    }
}

private fun time(
    hour: String,
    minute: String,
    half: String,
): LocalTime? {
    val typed = hour.toInt()
    val hours =
        when (half.lowercase()) {
            // "6" alone could be the morning or the evening.
            "" -> typed.takeIf { minute.isNotEmpty() }

            "am" -> (typed % NOON).takeIf { typed in 1..NOON }

            else -> (typed % NOON + NOON).takeIf { typed in 1..NOON }
        }
    return hours?.let { parsed { LocalTime.of(it, minute.ifEmpty { "0" }.toInt()) } }
}

private fun <T> parsed(parse: () -> T): T? =
    try {
        parse()
    } catch (_: DateTimeException) {
        null
    }
