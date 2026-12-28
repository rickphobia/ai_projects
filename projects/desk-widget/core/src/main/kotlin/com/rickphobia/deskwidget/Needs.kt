package com.rickphobia.deskwidget

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Epoch seconds as integer, float or string. */
object Epoch : JsonTransformingSerializer<Long>(Long.serializer()) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        if (element is JsonPrimitive) JsonPrimitive(element.content.substringBefore('.')) else element
}

@Serializable
data class NeedOption(
    val label: String = "",
    val note: String = "",
)

@Serializable
data class NeedQuestion(
    val text: String = "",
    val options: List<NeedOption> = emptyList(),
    val many: Boolean = false,
)

@Serializable
data class Need(
    val id: String = "",
    val ai: String = "",
    val title: String = "",
    val card: String = "",
    @Serializable(with = Epoch::class) val since: Long? = null,
    val questions: List<NeedQuestion> = emptyList(),
    val can: String = "open",
    val chat: String = "",
    val where: String = "",
    val state: String = "",
    val error: String = "",
    val ring: Boolean = false,
)

@Serializable
data class News(
    val id: String = "",
    @Serializable(with = Epoch::class) val at: Long? = null,
    val title: String = "",
    val text: String = "",
    val ring: Boolean = false,
)

@Serializable
data class NeedDraft(
    val picks: Map<Int, List<Int>> = emptyMap(),
    val texts: Map<Int, String> = emptyMap(),
)

/** One answer entry sent for a question inside the `answer` call's JSON list. */
sealed interface NeedReply {
    data class Picks(
        val indices: List<Int>,
    ) : NeedReply

    data class Text(
        val value: String,
    ) : NeedReply
}

/** Encodes the ordered list of answers as the compact JSON string expected by the door. */
fun needAnswerJson(replies: List<NeedReply>): String =
    buildJsonArray {
        for (entry in replies) {
            add(
                buildJsonObject {
                    when (entry) {
                        is NeedReply.Picks -> {
                            put("pick", buildJsonArray { entry.indices.sorted().distinct().forEach(::add) })
                        }
                        is NeedReply.Text -> put("text", entry.value)
                    }
                },
            )
        }
    }.toString()

/** The short status phrase for a Needs you row. */
fun needStatus(need: Need): String =
    when (need.state) {
        "sending" -> "sending your answer"
        "failed" -> "failed"
        "unsure" -> "unsure"
        else -> if (need.ai.isNotBlank()) "${need.ai} waits" else "waits for you"
    }

/** One Needs you row shown in the Tasks widget list. */
data class NeedRow(
    val need: Need,
) : Row {
    val status: String = needStatus(need)
    val detail: String = line(need.card, status)
    val warn: Boolean = need.state == "failed" || need.state == "unsure"
    val highlight: String? = status.takeIf { warn }
}

private val undoTime: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

fun undoLabel(
    who: String?,
    now: ZonedDateTime,
): String {
    val time = now.format(undoTime)
    val target = who?.takeIf(String::isNotBlank)
    return if (target != null) "Sending to $target: $time" else "Sending: $time"
}
