package com.rickphobia.ricknotes.core.scratch

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * One thing to start, suggested or from the student's queue. [course] is its Course folder's tree path,
 * or null while the receiver doesn't know which folder of this tablet that is.
 */
@Serializable
data class StartEntry(
    val id: String,
    val title: String,
    val courseName: String,
    val why: String? = null,
    val course: String? = null,
)

/** A course the receiver knows, and its Course folder's tree path once it knows that too. */
@Serializable
data class StartCourse(
    val id: String,
    val name: String,
    val course: String? = null,
)

/** What the Start window offers, as the receiver last told it. */
@Serializable
data class StartsList(
    val suggested: List<StartEntry> = emptyList(),
    val queue: List<StartEntry> = emptyList(),
    val courses: List<StartCourse> = emptyList(),
) {
    val isQueueFull: Boolean get() = queue.size >= MAX_QUEUE

    /** What the course in [folder] is called, or null when the receiver doesn't know that folder. */
    fun nameOf(folder: String): String? = courses.firstOrNull { it.course == folder }?.name

    /**
     * Whether the student has to say which course [folder] is before a Start or an entry goes out for it.
     * An [entry] without a folder tells the receiver that itself. A receiver that names no courses isn't asked.
     */
    fun asksCourse(
        folder: String,
        entry: StartEntry? = null,
    ): Boolean {
        val saysItself = entry != null && entry.course == null
        return courses.isNotEmpty() && nameOf(folder) == null && !saysItself
    }

    /** The courses to pick from for a folder nobody knows, those without a folder first. */
    val coursesToAsk: List<StartCourse> get() = courses.sortedBy { it.course != null }

    /** Those of [folder]'s course first, else in the receiver's order. */
    fun startingWith(folder: String?): StartsList =
        copy(suggested = suggested.sortedBy { it.course != folder }, queue = queue.sortedBy { it.course != folder })

    companion object {
        const val MAX_SUGGESTED = 4
        const val MAX_QUEUE = 50

        /** Null when it isn't such a list. An entry that can't be read is passed over. */
        fun decode(body: ByteArray): StartsList? {
            val answer =
                try {
                    Json.parseToJsonElement(body.decodeToString()) as? JsonObject
                } catch (_: IllegalArgumentException) {
                    null
                }
            if ((answer?.get("v") as? JsonPrimitive)?.intOrNull != 1) return null
            return StartsList(
                answer.each("suggested", ::entryOf).distinctBy { it.id }.take(MAX_SUGGESTED),
                answer.each("queue", ::entryOf).distinctBy { it.id }.take(MAX_QUEUE),
                answer.each("courses", ::courseOf).distinctBy { it.id },
            )
        }
    }
}

private fun <T : Any> JsonObject.each(
    name: String,
    read: (JsonObject) -> T?,
): List<T> = (get(name) as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(read) }

private fun entryOf(entry: JsonObject): StartEntry? {
    val id = entry.text("id")
    val title = entry.text("title")
    if (id == null || title == null) return null
    return StartEntry(id, title, entry.text("courseName").orEmpty(), entry.text("why"), entry.text("course"))
}

private fun courseOf(course: JsonObject): StartCourse? =
    course.text("id")?.let { StartCourse(it, course.text("name") ?: it, course.text("course")) }

// An id may be a number: the app's own are.
private fun JsonObject.text(name: String): String? {
    val value: JsonElement? = get(name)
    return (value as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.takeIf { it.isNotBlank() }
}
