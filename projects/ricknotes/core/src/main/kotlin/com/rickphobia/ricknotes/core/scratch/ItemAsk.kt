package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.session.PageRect
import kotlinx.serialization.Serializable

/** What `GET /new`'s `can` lists when the receiver takes circled Asks on AI panel items. */
const val CIRCLE = "circle"

/**
 * Which item in the AI panel an Ask is about: [kind] is `"lesson"`, `"reply"` or `"ask"` (or another
 * string from a newer tablet's marker), and [id] is a lesson's id, a reply's `<question-id>-<n>`, or
 * an own question's timestamp, always as text.
 */
@Serializable
data class ItemAbout(
    val kind: String,
    val id: String,
) {
    companion object {
        const val LESSON = "lesson"
        const val REPLY = "reply"
        const val ASK = "ask"
    }
}

/**
 * The student's own question about an item in the AI panel. [boxPt], [widthPt] and [heightPt] count
 * in the picture's own pixels, with [boxPt] cut to the picture.
 */
data class ItemAsk(
    val about: ItemAbout,
    val boxPt: PageRect,
    val widthPt: Float,
    val heightPt: Float,
)

/** An Ask about an AI panel item whose marker is on disk under [timestamp]. */
class SentItemAsk(
    val ask: ItemAsk,
    val timestamp: Long,
)
