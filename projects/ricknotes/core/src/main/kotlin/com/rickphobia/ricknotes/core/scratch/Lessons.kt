package com.rickphobia.ricknotes.core.scratch

import java.io.IOException
import java.nio.file.Path

/**
 * An explanation from the study chat, with nothing to answer. [id] is when it was made, in ms. Its
 * [drawing] is a page that moves under a finger, and [picture] then shows wherever that can't. Its
 * [topic] names where it sits in the course, beside its heading.
 */
data class Lesson(
    val id: Long,
    override val picture: ReplyFile?,
    override val size: PngSize?,
    override val words: String?,
    val drawing: ReplyFile? = null,
    val topic: LessonTopic? = null,
    val topicNumbers: List<String> = emptyList(),
) : Arrived

/** The `lessons` folder in a Document's scratch pad, read like `replies`: see [Replies]. */
class Lessons(
    pdf: Path,
    received: Path? = null,
    unreadable: (ReplyFile, IOException) -> Unit = { _, _ -> },
) {
    private val items = ArrivedItems(ScratchStore(pdf).folder.resolve(FOLDER), received, ::lessonKey, unreadable)

    /** The Lessons, oldest first. Call it off the main thread. */
    @Throws(IOException::class)
    fun look(): List<Lesson> =
        items
            .look()
            .map { (id, item) ->
                Lesson(
                    id,
                    item.picture,
                    item.size,
                    item.words,
                    item.drawing,
                    item.about?.topic,
                    item.about?.topicNumbers.orEmpty(),
                )
            }.sortedBy { it.id }

    internal companion object {
        const val FOLDER = "lessons"
    }
}

// Named like asked questions: the time in ms. Only a Lesson can have a drawing or a topic.
private fun lessonKey(name: String): Long? =
    when {
        name.endsWith(DRAWING) -> askedKey(name.removeSuffix(DRAWING) + WORDS)
        name.endsWith(TOPIC) -> askedKey(name.removeSuffix(TOPIC) + WORDS)
        else -> askedKey(name)
    }
