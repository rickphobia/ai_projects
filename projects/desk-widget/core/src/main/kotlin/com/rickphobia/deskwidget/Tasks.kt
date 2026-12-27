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
        listOfNotNull(card.meta, card.due, card.busy?.takeUnless { it == "a chat is on it" })
            .filter(String::isNotBlank)
            .joinToString(" · ")
}

data class Tasks(
    val total: String,
    val done: String,
    val auto: String,
    val waiting: String,
    val sleep: String,
    val filtered: Boolean,
    val rows: List<Row>,
    val empty: String,
)

private val leadingNumber = Regex("""^\d+\b""")

fun tasks(
    answer: Answer,
    done: Boolean,
): Tasks =
    with(answer) {
        val count = leadingNumber.find(auto.words.orEmpty())?.value
        Tasks(
            leadingNumber.find(total.orEmpty())?.value ?: UNKNOWN,
            Regex("""\d+""").find(finished.text.orEmpty())?.value ?: UNKNOWN,
            auto.levelName(),
            count?.let { "Waiting $it" } ?: "Waiting",
            if (sleep.on == true) "Asleep" else "Sleep",
            filter.on == true || sort.on == true,
            if (done) finished.cards.map(::Task) else openRows(),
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

private fun Answer.openRows(): List<Row> =
    buildList {
        val (working, next) = cards.partition { it.part == 0 }
        if (working.isNotEmpty()) {
            add(Heading("Working", load(load.texts.firstOrNull()).builders ?: UNKNOWN))
            addAll(working.map(::Task))
        }
        if (next.isNotEmpty()) {
            // The desk may send only the first cards: a plain count would then be too low.
            add(Heading("Next", if (more > 0) "${next.size}+" else next.size.toString()))
            addAll(next.map(::Task))
        }
    }
