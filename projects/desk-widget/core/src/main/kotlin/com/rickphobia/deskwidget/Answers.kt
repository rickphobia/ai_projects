package com.rickphobia.deskwidget

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer

/** Shown for every value the desk did not send. */
const val UNKNOWN = "–"

val json =
    Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

/** The desk sends some values as a number or as yes and no (an end is 0 or a time); the door takes only words. */
object Plain : JsonTransformingSerializer<String>(String.serializer()) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        if (element is JsonPrimitive) JsonPrimitive(element.content) else element
}

@Serializable
data class Envelope(
    val time: Long? = null,
    val answer: Answer? = null,
    val error: String? = null,
)

/** All answers in one shape: the list, the desk, one card, a search, the chat servers and a refill. */
@Serializable
data class Answer(
    val phone: String? = null,
    val cards: List<Card> = emptyList(),
    val total: String? = null,
    val more: Int = 0,
    val finished: Finished = Finished(),
    val empty: String? = null,
    val said: String? = null,
    val filter: Option = Option(),
    val sort: Sort = Sort(),
    val choices: List<Choice> = emptyList(),
    val auto: Auto = Auto(),
    val sleep: Sleep = Sleep(),
    val roles: Roles = Roles(),
    val load: Load = Load(),
    val accounts: List<Account> = emptyList(),
    val jobs: Jobs = Jobs(),
    val refill: Refill? = null,
    val usage: Usage = Usage(),
    val chats: List<Option>? = null,
    val servers: List<Option>? = null,
    val reading: Boolean = false,
    val id: String? = null,
    val name: String? = null,
    val title: String? = null,
    val state: String? = null,
    val label: String? = null,
    val due: String? = null,
    val about: String? = null,
    @SerialName("about_files") val files: String? = null,
    val text: String? = null,
    @Serializable(with = Epoch::class) val at: Long? = null,
    val stale: Boolean = false,
    val asleep: Boolean? = null,
    val rows: List<Need> = emptyList(),
    val news: List<News> = emptyList(),
    val outcome: String? = null,
)

@Serializable
data class Load(
    val texts: List<String> = emptyList(),
    val cpu: Double? = null,
    val used: Double? = null,
    val total: Double? = null,
    val builders: Int? = null,
    val most: Int? = null,
    val busy: Boolean? = null,
    val top: List<TopProcess>? = null,
)

@Serializable
data class TopProcess(
    val name: String? = null,
    val cores: Double? = null,
)

@Serializable
data class Option(
    val id: String? = null,
    val name: String? = null,
    val on: Boolean? = null,
    @Serializable(with = Plain::class) val value: String? = null,
    val dot: String? = null,
)

@Serializable
data class Sort(
    val on: Boolean? = null,
    val moves: Boolean? = null,
    val options: List<Option> = emptyList(),
)

@Serializable
data class Choice(
    val key: String? = null,
    val name: String? = null,
    val options: List<Option> = emptyList(),
)

@Serializable
data class Auto(
    val on: Boolean? = null,
    val level: String? = null,
    val levels: List<Option> = emptyList(),
    val words: String? = null,
    val confirm: String? = null,
    val spending: String? = null,
    val chats: List<Saving> = emptyList(),
)

/** What a chat says while it saves its work. */
@Serializable
data class Saving(
    val name: String? = null,
    val text: String? = null,
    val state: String? = null,
)

@Serializable
data class Sleep(
    val on: Boolean? = null,
    val words: String? = null,
    val times: List<Wake> = emptyList(),
    val pause: Pause = Pause(),
)

@Serializable
data class Wake(
    val value: String? = null,
    val name: String? = null,
    val on: Boolean? = null,
    val pause: Boolean? = null,
)

@Serializable
data class Pause(
    val on: Boolean? = null,
    val can: Boolean? = null,
    val name: String? = null,
)

@Serializable
data class Finished(
    val text: String? = null,
    val cards: List<Card> = emptyList(),
)

@Serializable
data class Card(
    val id: String? = null,
    val name: String? = null,
    val title: String? = null,
    val state: String? = null,
    val label: String? = null,
    val dot: String? = null,
    val part: Int? = null,
    val meta: String? = null,
    @SerialName("due") val date: String? = null,
    @SerialName("due_text") val due: String? = null,
    val late: Boolean = false,
    val busy: String? = null,
    val who: String? = null,
)

@Serializable
data class Account(
    val id: String? = null,
    val name: String? = null,
    val short: String? = null,
    val plan: String? = null,
    val week: Window? = null,
    val five: Window? = null,
    val stale: Boolean = false,
    val use: Use = Use(),
    val kept: Kept = Kept(),
    val saved: Int? = null,
)

@Serializable
data class Use(
    val on: Boolean? = null,
    @Serializable(with = Plain::class) val shared: String? = null,
)

@Serializable
data class Kept(
    val five: Int? = null,
    val week: Int? = null,
    @Serializable(with = Plain::class) val shared: String? = null,
)

@Serializable
data class Window(
    val left: Double? = null,
    val resets: Long? = null,
    val short: String? = null,
    val long: String? = null,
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
    val long: String? = null,
    val how: String? = null,
)
