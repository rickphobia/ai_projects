package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.session.writeSafely
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path

/**
 * A question the study chat asked, to be answered on a page of its own. [id] is when it was asked, in
 * ms.
 */
data class Asked(
    val id: Long,
    override val picture: ReplyFile?,
    override val size: PngSize?,
    override val words: String?,
    val topicNumbers: List<String> = emptyList(),
) : Arrived

/** That a Question answers the asked question [askedId], shown over the first [headPt] of its page. */
@Serializable
data class AskedLink(
    val askedId: Long,
    val headPt: Float,
) {
    init {
        require(askedId > 0)
        require(headPt.isFinite() && headPt > 0)
    }
}

/**
 * The `asked` folder in a Document's scratch pad, read like `replies`: see [Replies]. The questions
 * passed over with Next are noted in [skips], a file of the app's own.
 */
class AskedQuestions(
    pdf: Path,
    received: Path? = null,
    private val skips: Path? = null,
    unreadable: (ReplyFile, IOException) -> Unit = { _, _ -> },
) {
    private val items = ArrivedItems(ScratchStore(pdf).folder.resolve(FOLDER), received, ::askedItemKey, unreadable)

    /** The asked questions, oldest first. Call it off the main thread. */
    @Throws(IOException::class)
    fun look(): List<Asked> =
        items
            .look()
            .map { (id, item) -> Asked(id, item.picture, item.size, item.words, item.about?.topicNumbers.orEmpty()) }
            .sortedBy { it.id }

    /** The questions passed over. A record that can't be read only brings their badge back. */
    @Throws(IOException::class)
    fun skipped(): Set<Long> =
        try {
            skips?.let { Json.decodeFromString<Set<Long>>(Files.readAllBytes(it).decodeToString()) }.orEmpty()
        } catch (_: NoSuchFileException) {
            emptySet()
        } catch (_: IllegalArgumentException) {
            emptySet()
        }

    @Throws(IOException::class)
    fun skip(id: Long) =
        // Two Panes can show one Document, and both then keep its record.
        synchronized(lock) {
            if (skips != null) {
                Files.createDirectories(skips.parent)
                writeSafely(skips, Json.encodeToString(skipped() + id).encodeToByteArray())
            }
        }

    internal companion object {
        private val lock = Any()
        const val FOLDER = "asked"
    }
}

// Eighteen digits always fit a Long. No leading zeros, so no two names mean the same question.
private val ASKED_NAME = Regex("""([1-9]\d{0,17})\.(?:png|md)""")

/** The ID in the [name] of an asked question's file, or null if it is something else. */
internal fun askedKey(name: String): Long? =
    ASKED_NAME
        .matchEntire(name)
        ?.groupValues
        ?.get(1)
        ?.toLong()

// Keeps askedKey unchanged for callers that treat a match as "there is an item".
private fun askedItemKey(name: String): Long? =
    if (name.endsWith(TOPIC)) askedKey(name.removeSuffix(TOPIC) + WORDS) else askedKey(name)
