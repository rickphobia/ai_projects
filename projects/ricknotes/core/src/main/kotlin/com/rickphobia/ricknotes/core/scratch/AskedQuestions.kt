package com.rickphobia.ricknotes.core.scratch

import kotlinx.serialization.Serializable
import java.io.IOException
import java.nio.file.Path

/**
 * A question the study chat asked, to be answered on a page of its own. [id] is when it was asked, in
 * ms. The rest is as in [Reply]: a picture, its words, or both.
 */
data class Asked(
    val id: Long,
    val picture: ReplyFile?,
    val size: PngSize?,
    val words: String?,
)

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

/** The `asked` folder in a Document's scratch pad, read like `replies`: see [Replies]. */
class AskedQuestions(
    pdf: Path,
    received: Path? = null,
    unreadable: (ReplyFile, IOException) -> Unit = { _, _ -> },
) {
    private val items = ArrivedItems(ScratchStore(pdf).folder.resolve(FOLDER), received, ::askedKey, unreadable)

    /** The asked questions, oldest first. Call it off the main thread. */
    @Throws(IOException::class)
    fun look(): List<Asked> =
        items.look().map { (id, item) -> Asked(id, item.picture, item.size, item.words) }.sortedBy { it.id }

    internal companion object {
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
