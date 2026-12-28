package com.rickphobia.deskwidget

import kotlinx.serialization.Serializable
import java.time.ZonedDateTime

enum class Kind { AUTO, WAITING, SLEEP, ORDER, IDEA, SEARCH, CARD, NEEDS, CPU, USAGE, ALL, CHATS, JOB, ACCOUNT, REFILL }

/** Which box: [of] is the card, the job, the account or the plan it is about. */
@Serializable
data class Box(
    val kind: Kind,
    val of: String = "",
) {
    /** The answer it shows, which is asked for again when it is old. */
    val feed: Feed
        get() =
            when (kind) {
                Kind.NEEDS -> Feed.NEEDS
                Kind.CPU, Kind.USAGE, Kind.ALL, Kind.CHATS, Kind.ACCOUNT, Kind.REFILL -> Feed.DESK
                else -> Feed.TASKS
            }
}

/** What he typed and ticked in a box and has not sent. An error leaves it as it is. */
@Serializable
data class Draft(
    val text: String = "",
    val label: String? = null,
    val due: String? = null,
    val date: String = "",
    val dating: Boolean = false,
    val query: String = "",
    val finished: Boolean = false,
    val plans: List<String>? = null,
    val end: String? = null,
    val time: String = "",
    val pause: Boolean? = null,
    val answers: Map<String, NeedDraft> = emptyMap(),
) {
    /** After [change] was made, only what was sent with it is gone: not an idea he went on typing. */
    fun sent(change: Change): Draft =
        when (change) {
            is Change.Idea -> if (ideaText(text) == change.text) Draft(query = query, finished = finished) else this
            is Change.Due -> copy(date = "", dating = false)
            is Change.UseAll -> copy(plans = null, end = null, time = "")
            is Change.Answer -> copy(answers = answers - change.id)
            else -> this
        }
}

/** What a tap in a box does. */
sealed interface Tap {
    data class Send(
        val change: Change,
    ) : Tap

    /** [draft] is what the other box starts with, if not with what is there. */
    data class Open(
        val box: Box,
        val draft: Draft? = null,
    ) : Tap

    data class Write(
        val draft: Draft,
    ) : Tap

    data class Filter(
        val choices: Choices,
    ) : Tap

    data class Find(
        val call: Call,
    ) : Tap

    /** The desk's own page, on the owner's private network. */
    data object Page : Tap

    /** Opens a chat app, web page or card box from Needs you. */
    data class Jump(
        val target: com.rickphobia.deskwidget.Jump,
    ) : Tap
}

enum class Tone { PLAIN, SOFT, WARN }

/** One part of a box, from top to bottom. */
sealed interface Item

data class Words(
    val text: String,
    val tone: Tone = Tone.PLAIN,
) : Item

data class Header(
    val text: String,
) : Item

/**
 * Something to tap; without a [tap] it only shows. [on] marks the present choice. [sure] is what it says while it
 * waits for its second tap.
 */
data class Pick(
    val name: String,
    val tap: Tap?,
    val on: Boolean = false,
    val note: String? = null,
    val dot: String? = null,
    val sure: String? = null,
) : Item

/** Short choices side by side. */
data class Chips(
    val picks: List<Pick>,
) : Item

/** A line with small buttons at its end. */
data class Buttons(
    val name: Pick,
    val picks: List<Pick>,
) : Item

data class Field(
    val hint: String,
    val value: String,
    val lines: Int = 1,
    val write: (String) -> Draft,
) : Item

data class Sheet(
    val title: String,
    val items: List<Item>,
)

/**
 * All a box knows. [tasks] and [desk] are the last answers, with the guess already in them; [card] and [found] are what
 * the box itself asked for.
 */
data class Facts(
    val tasks: Answer = Answer(),
    val desk: Answer = Answer(),
    val needs: Answer? = null,
    val choices: Choices = Choices(),
    val draft: Draft = Draft(),
    val card: Answer? = null,
    val found: Answer? = null,
    val now: ZonedDateTime,
)

fun sheet(
    box: Box,
    facts: Facts,
): Sheet =
    when (box.kind) {
        Kind.AUTO -> autoBox(facts)
        Kind.WAITING -> waitingBox(facts)
        Kind.SLEEP -> sleepBox(facts)
        Kind.ORDER -> orderBox(facts)
        Kind.IDEA -> ideaBox(facts)
        Kind.SEARCH -> searchBox(facts)
        Kind.CARD -> cardBox(box.of, facts)
        Kind.NEEDS -> needsBox(box.of, facts)
        else -> deskSheet(box, facts)
    }

private fun deskSheet(
    box: Box,
    facts: Facts,
): Sheet =
    when (box.kind) {
        Kind.CPU -> cpuBox(facts)
        Kind.USAGE -> usageBox(facts)
        Kind.ALL -> allBox(facts)
        Kind.CHATS -> chatsBox(facts)
        Kind.JOB -> jobBox(box.of, facts)
        Kind.REFILL -> refillBox(box.of, facts)
        else -> accountBox(box.of, facts)
    }

/** The words as an item, or nothing when the desk sent none. */
internal fun said(
    text: String?,
    tone: Tone = Tone.SOFT,
): Words? = text?.takeIf(String::isNotBlank)?.let { Words(it, tone) }

/** The parts that say something, each once. */
internal fun line(vararg parts: String?): String = parts.filterNot { it.isNullOrBlank() }.distinct().joinToString(" · ")

internal const val NOTHING = "The desk sent nothing about this."
