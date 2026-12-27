package com.rickphobia.deskwidget

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Shown for every value the desk did not send. */
const val UNKNOWN = "–"

val json =
    Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

@Serializable
data class Envelope(
    val time: Long? = null,
    val answer: Answer? = null,
    val error: String? = null,
)

@Serializable
data class Answer(
    val phone: String? = null,
    val cards: List<Card> = emptyList(),
    val total: String? = null,
    val more: Int = 0,
    val finished: Finished = Finished(),
    val empty: String? = null,
    val filter: Option = Option(),
    val sort: Option = Option(),
    val auto: Auto = Auto(),
    val sleep: Option = Option(),
    val load: Load = Load(),
    val accounts: List<Account> = emptyList(),
    val jobs: Jobs = Jobs(),
    val refill: Refill? = null,
    val usage: Usage = Usage(),
    val chats: List<Option>? = null,
    val reading: Boolean = false,
)

@Serializable
data class Load(
    val texts: List<String> = emptyList(),
)

@Serializable
data class Option(
    val name: String? = null,
    val on: Boolean? = null,
    val value: String? = null,
)

@Serializable
data class Auto(
    val on: Boolean? = null,
    val level: String? = null,
    val levels: List<Option> = emptyList(),
    val words: String? = null,
)

@Serializable
data class Finished(
    val text: String? = null,
    val cards: List<Card> = emptyList(),
)

@Serializable
data class Card(
    val id: String? = null,
    val title: String? = null,
    val label: String? = null,
    val dot: String? = null,
    val part: Int? = null,
    val meta: String? = null,
    @SerialName("due_text") val due: String? = null,
    val late: Boolean = false,
    val busy: String? = null,
)

@Serializable
data class Usage(
    val presets: List<Option> = emptyList(),
)

@Serializable
data class Account(
    val name: String? = null,
    val plan: String? = null,
    val week: Window? = null,
    val five: Window? = null,
    val stale: Boolean = false,
    val use: Option = Option(),
    val kept: Kept = Kept(),
    val saved: Int? = null,
)

@Serializable
data class Kept(
    val five: Int? = null,
    val week: Int? = null,
    val shared: String? = null,
)

@Serializable
data class Window(
    val left: Double? = null,
    val resets: Long? = null,
    val short: String? = null,
)

@Serializable
data class Jobs(
    val run: Assignment = Assignment(),
    val build: Assignment = Assignment(),
    val check: Assignment = Assignment(),
)

@Serializable
data class Assignment(
    val now: String? = null,
)

@Serializable
data class Refill(
    val plan: String? = null,
    val short: String? = null,
)
