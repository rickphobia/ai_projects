package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke

private const val THREE_HOURS_MS = 3 * 60 * 60 * 1000L

/** The section headings this Lesson covers: JSON `topicNumbers` or title numbers, with `topic.number` first. */
val Lesson.headings: List<String>
    get() {
        val base = topicNumbers.ifEmpty { sectionNumbers(words, atStart = true) }
        val number = topic?.number ?: return base
        return if (number in base) base else listOf(number) + base
    }

/** The section numbers this asked question covers: JSON `topicNumbers` if present, else title numbers. */
val Asked.topics: List<String>
    get() = topicNumbers.ifEmpty { sectionNumbers(words, atStart = false) }

/** Whether [number] is [heading] itself or a subsection of it (`10.3` has `10.3.4`, `8.1.1` never has `8.1.12`). */
fun belongs(
    heading: String,
    number: String,
): Boolean = number == heading || number.startsWith("$heading.")

/** Sorted question page IDs answering an asked question that belongs to [heading]. */
fun questionPages(
    heading: String,
    pages: Map<Int, Long>,
    asked: List<Asked>,
): List<Int> {
    val matching =
        asked
            .filter { item -> item.topics.any { belongs(heading, it) } }
            .mapTo(mutableSetOf()) { it.id }
    return pages.filterValues { it in matching }.keys.sorted()
}

/**
 * The notes page written during the lesson for [asked], or null when no candidate lesson's window
 * contains strokes on a page in [pageOrder].
 *
 * Candidates are checked in order: lessons sharing a heading (either way round) made before the
 * question, newest first; those sharing one made after it, oldest first; then the last lesson before
 * it. A headed lesson's window runs until the next headed lesson (an unheaded lesson's until the next
 * lesson of any kind), at most 3 hours. The page with the most strokes wins, the earlier page on a tie.
 */
fun notesPage(
    asked: Asked,
    lessons: List<Lesson>,
    strokes: List<Stroke>,
    pageOrder: List<PageId>,
): PageId? {
    val indexByPage = pageOrder.withIndex().associate { (index, id) -> id to index }
    val placedStrokes = strokes.filter { it.pageId in indexByPage }
    if (lessons.isEmpty() || placedStrokes.isEmpty()) return null
    val sorted = lessons.sortedBy { it.id }
    val headingsById = sorted.associate { it.id to it.headings }
    val candidates = candidateIndices(asked, sorted, headingsById)
    return candidates.firstNotNullOfOrNull { index ->
        val (startMs, endMs) = lessonWindow(sorted, headingsById, index)
        val inWindow = placedStrokes.filter { it.drawnAtMs in startMs until endMs }
        mostStrokedPage(inWindow, indexByPage)
    }
}

private fun sharesHeading(
    lessonHeadings: List<String>,
    askedTopics: List<String>,
): Boolean =
    lessonHeadings.any { heading ->
        askedTopics.any { topic -> belongs(heading, topic) || belongs(topic, heading) }
    }

private fun candidateIndices(
    asked: Asked,
    sorted: List<Lesson>,
    headingsById: Map<Long, List<String>>,
): List<Int> {
    val askedTopics = asked.topics
    val matching =
        sorted.indices.filter { index ->
            sharesHeading(headingsById[sorted[index].id].orEmpty(), askedTopics)
        }
    val before = matching.filter { sorted[it].id <= asked.id }.reversed()
    val after = matching.filter { sorted[it].id > asked.id }
    val lastBefore = sorted.indexOfLast { it.id <= asked.id }.takeIf { it >= 0 }
    return (before + after + listOfNotNull(lastBefore)).distinct()
}

private fun lessonWindow(
    sorted: List<Lesson>,
    headingsById: Map<Long, List<String>>,
    index: Int,
): Pair<Long, Long> {
    val startMs = sorted[index].id
    val hasHeadings = headingsById[startMs].orEmpty().isNotEmpty()
    val next =
        ((index + 1) until sorted.size)
            .firstOrNull { !hasHeadings || headingsById[sorted[it].id].orEmpty().isNotEmpty() }
            ?.let { sorted[it] }
    val capped = startMs.coerceAtMost(Long.MAX_VALUE - THREE_HOURS_MS) + THREE_HOURS_MS
    val endMs = if (next != null) minOf(capped, next.id) else capped
    return startMs to endMs
}

private fun mostStrokedPage(
    strokes: List<Stroke>,
    indexByPage: Map<PageId, Int>,
): PageId? =
    strokes
        .groupingBy { it.pageId }
        .eachCount()
        .entries
        .minWithOrNull(compareByDescending<Map.Entry<PageId, Int>> { it.value }.thenBy { indexByPage.getValue(it.key) })
        ?.key
