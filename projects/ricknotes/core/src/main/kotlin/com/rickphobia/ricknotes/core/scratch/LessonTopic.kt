package com.rickphobia.ricknotes.core.scratch

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.file.Files

/** The ending of a Lesson's topic file: a small JSON object naming where it sits in the course. */
internal const val TOPIC = ".json"

/** A bigger file isn't read: the item still shows, with no topic or numbers. */
const val MAX_TOPIC_BYTES = 10_000L

/** At most this many section numbers are kept from one item's JSON. */
const val MAX_TOPIC_NUMBERS = 50

private const val MAX_NUMBER_CHARS = 12
private val TOPIC_NUMBER = Regex("""[0-9A-Za-z]+(\.[0-9A-Za-z]+)*""")
private val WHOLE_NUMBER = Regex("""[1-9]\d{0,2}""")
private val topicJson = Json { ignoreUnknownKeys = true }

/** Where a Lesson sits in the course, shown beside its heading (e.g. `7.1 · topic 1 of 6`). */
@Serializable
data class LessonTopic(
    val number: String,
    val at: Int,
    val of: Int,
    val chapterAt: Int? = null,
    val chapterOf: Int? = null,
) {
    /** The file's text, as kept beside the Lesson in `<id>.json`. */
    internal fun encode(): String = topicJson.encodeToString(TopicFile(topic = this))
}

/** Metadata kept beside a Lesson or asked question in `<id>.json`. */
@Serializable
internal data class TopicFile(
    val topic: LessonTopic? = null,
    val topicNumbers: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = topic == null && topicNumbers.isEmpty()

    /** The file's text, omitting fields that are absent or empty. */
    fun encode(): String = topicJson.encodeToString(this)
}

/** Reads the topic and section numbers from this JSON file, or null when unreadable, too big or empty. */
@Throws(IOException::class)
internal fun ReplyFile.topicFile(): TopicFile? =
    if (bytes > MAX_TOPIC_BYTES) {
        null
    } else {
        readSmallBytes()?.let(::decodeStrictUtf8)?.let(::parseTopicFile)
    }

/** Decodes valid section numbers from a `"topicNumbers"` JSON array; bad ones are dropped, at most 50. */
internal fun decodeTopicNumbers(element: JsonElement?): List<String> =
    (element as? JsonArray)
        ?.mapNotNull { it.topicNumber() }
        ?.distinct()
        ?.take(MAX_TOPIC_NUMBERS)
        .orEmpty()

/** Decodes and checks a `"topic"` JSON value; anything invalid or of another JSON type gives null. */
internal fun decodeLessonTopic(element: JsonElement?): LessonTopic? {
    val obj = element as? JsonObject ?: return null
    val number = obj["number"].topicNumber()
    val at = obj["at"].wholeInRange()
    val of = obj["of"].wholeInRange()
    return if (number != null && at != null && of != null) {
        LessonTopic(number, at, of).takeIf { it.at <= it.of }?.withChapter(obj)
    } else {
        null
    }
}

private fun LessonTopic.withChapter(obj: JsonObject): LessonTopic {
    val chapterAt = obj["chapterAt"].wholeInRange()
    val chapterOf = obj["chapterOf"].wholeInRange()
    return if (chapterAt != null && chapterOf != null && chapterAt <= chapterOf) {
        copy(chapterAt = chapterAt, chapterOf = chapterOf)
    } else {
        this
    }
}

private fun ReplyFile.readSmallBytes(): ByteArray? =
    Files.newInputStream(path).use { stream ->
        val buffer = ByteArray(MAX_TOPIC_BYTES.toInt() + 1)
        var length = 0
        while (length < buffer.size) {
            val read = stream.read(buffer, length, buffer.size - length)
            if (read < 0) break
            length += read
        }
        if (length > MAX_TOPIC_BYTES) null else buffer.copyOf(length)
    }

private fun decodeStrictUtf8(raw: ByteArray): String? =
    try {
        Charsets.UTF_8
            .newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(raw))
            .toString()
    } catch (_: CharacterCodingException) {
        null
    }

private fun parseTopicFile(text: String): TopicFile? =
    try {
        val obj = topicJson.parseToJsonElement(text) as? JsonObject ?: return null
        val topic = decodeLessonTopic(obj["topic"])
        val numbers = decodeTopicNumbers(obj["topicNumbers"])
        TopicFile(topic, numbers).takeUnless { it.isEmpty }
    } catch (_: IllegalArgumentException) {
        null
    }

private fun JsonElement?.topicNumber(): String? =
    (this as? JsonPrimitive)
        ?.takeIf { it.isString }
        ?.content
        ?.takeIf { it.length <= MAX_NUMBER_CHARS && TOPIC_NUMBER.matches(it) }

private fun JsonElement?.wholeInRange(): Int? =
    (this as? JsonPrimitive)
        ?.takeIf { !it.isString }
        ?.content
        ?.takeIf { WHOLE_NUMBER.matches(it) }
        ?.toInt()
