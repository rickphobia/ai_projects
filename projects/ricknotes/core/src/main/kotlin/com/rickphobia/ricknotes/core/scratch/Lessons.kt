package com.rickphobia.ricknotes.core.scratch

import java.io.IOException
import java.nio.file.Path

/** An explanation from the study chat, with nothing to answer. [id] is when it was made, in ms. */
data class Lesson(
    val id: Long,
    override val picture: ReplyFile?,
    override val size: PngSize?,
    override val words: String?,
) : Arrived

/** The `lessons` folder in a Document's scratch pad, read like `replies`: see [Replies]. */
class Lessons(
    pdf: Path,
    received: Path? = null,
    unreadable: (ReplyFile, IOException) -> Unit = { _, _ -> },
) {
    // Named like asked questions: the time in ms.
    private val items = ArrivedItems(ScratchStore(pdf).folder.resolve(FOLDER), received, ::askedKey, unreadable)

    /** The Lessons, oldest first. Call it off the main thread. */
    @Throws(IOException::class)
    fun look(): List<Lesson> =
        items.look().map { (id, item) -> Lesson(id, item.picture, item.size, item.words) }.sortedBy { it.id }

    internal companion object {
        const val FOLDER = "lessons"
    }
}
