package com.rickphobia.deskwidget

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

fun needsCall(): Call = Call("needs", emptyMap())

fun calmCall(): Call = Call("calm", emptyMap())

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
                            put(
                                "pick",
                                buildJsonArray {
                                    entry.indices
                                        .sorted()
                                        .distinct()
                                        .forEach(::add)
                                },
                            )
                        }

                        is NeedReply.Text -> {
                            put("text", entry.value)
                        }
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

private const val UNDO_SUMMARY_LIMIT = 40
private val undoWhitespace = Regex("""\s+""")

private fun decodeNeedReplies(answerJson: String): List<NeedReply> =
    try {
        json
            .parseToJsonElement(answerJson)
            .jsonArray
            .mapNotNull { element ->
                val obj = element.jsonObject
                val text = obj["text"]?.jsonPrimitive?.content
                val picks = obj["pick"]?.jsonArray?.mapNotNull { it.jsonPrimitive.intOrNull }
                when {
                    text != null -> NeedReply.Text(text)
                    picks != null -> NeedReply.Picks(picks)
                    else -> null
                }
            }
    } catch (_: SerializationException) {
        emptyList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }

private fun truncateUndo(text: String): String {
    val clean = text.replace(undoWhitespace, " ").trim()
    val count = clean.codePointCount(0, clean.length)
    return if (count <= UNDO_SUMMARY_LIMIT) {
        clean
    } else {
        clean.substring(0, clean.offsetByCodePoints(0, UNDO_SUMMARY_LIMIT - 1)) + "…"
    }
}

fun undoLabel(
    need: Need,
    replies: List<NeedReply>,
): String {
    val parts =
        replies.flatMapIndexed { qIndex, reply ->
            when (reply) {
                is NeedReply.Text -> {
                    listOf(reply.value)
                }

                is NeedReply.Picks -> {
                    val options =
                        need.questions
                            .getOrNull(qIndex)
                            ?.options
                            .orEmpty()
                    reply.indices.sorted().distinct().map { index ->
                        options.getOrNull(index)?.label?.ifBlank { UNKNOWN } ?: UNKNOWN
                    }
                }
            }
        }
    val summary = truncateUndo(parts.joinToString(", "))
    val target = need.ai.takeIf(String::isNotBlank)
    return if (target != null) "Sending to $target: $summary" else "Sending: $summary"
}

fun undoLabel(
    need: Need?,
    answerJson: String,
): String = undoLabel(need ?: Need(), decodeNeedReplies(answerJson))
