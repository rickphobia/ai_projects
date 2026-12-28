package com.rickphobia.deskwidget

sealed interface Row

data class Heading(
    val name: String,
    val count: String,
) : Row

data class Task(
    val card: Card,
) : Row {
    val detail =
        listOfNotNull(card.meta, card.due, card.status())
            .filter(String::isNotBlank)
            .joinToString(" · ")
}

private fun Card.status(): String? {
    val owner = who?.takeIf(String::isNotBlank)
    val state = busy?.takeIf(String::isNotBlank)
    return when {
        state == "a chat is on it" -> owner
        state != null -> state
        part == 0 -> owner
        else -> null
    }
}

data class Tasks(
    val total: String,
    val done: String,
    val auto: String,
    val waiting: String,
    val asleep: Boolean,
    val filtered: Boolean,
    val rows: List<Row>,
    val empty: String,
)

private val leadingNumber = Regex("""^\d+\b""")

fun tasks(
    answer: Answer,
    done: Boolean,
    needs: Answer? = null,
): Tasks =
    with(answer) {
        val count = leadingNumber.find(auto.words.orEmpty())?.value
        val filtered = filter.on == true || sort.on == true
        Tasks(
            leadingNumber.find(total.orEmpty())?.value ?: UNKNOWN,
            Regex("""\d+""").find(finished.text.orEmpty())?.value ?: UNKNOWN,
            auto.levelName(),
            count?.let { "Waiting $it" } ?: "Waiting",
            sleep.on == true,
            filtered,
            if (done) finished.cards.map(::Task) else openRows(if (filtered) null else needs),
            (if (done) finished.text else empty) ?: UNKNOWN,
        )
    }

private fun Auto.levelName(): String {
    if (on == null) return UNKNOWN
    val selected =
        levels.firstOrNull { it.on == true }
            ?: levels.firstOrNull { it.value != null && it.value == level }
    return selected?.name ?: UNKNOWN
}

private fun Answer.openRows(needs: Answer?): List<Row> =
    buildList {
        val waiting = needs?.rows.orEmpty()
        if (waiting.isNotEmpty()) {
            add(Heading("Needs you", waiting.size.toString()))
            addAll(waiting.map(::NeedRow))
        }
        val (working, next) = cards.partition { it.part == 0 }
        if (working.isNotEmpty()) {
            add(Heading("Working", load(load).builders ?: UNKNOWN))
            addAll(working.map(::Task))
        }
        if (next.isNotEmpty()) {
            // The desk may send only the first cards: a plain count would then be too low.
            add(Heading("Next", if (more > 0) "${next.size}+" else next.size.toString()))
            addAll(next.map(::Task))
        }
    }
