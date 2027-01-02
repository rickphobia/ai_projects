package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.scratch.Asked
import com.rickphobia.ricknotes.core.scratch.Lesson
import com.rickphobia.ricknotes.core.scratch.headings
import com.rickphobia.ricknotes.core.scratch.questionPages

/**
 * One section heading under a Lesson and the question pages linked to it. [loaded] is false until
 * both the asked questions have been read and the pad is held, so loading never reads as empty.
 */
internal data class HeadingLink(
    val heading: String,
    val questionIds: List<Int>,
    val loaded: Boolean,
)

/** Links each section heading of [lesson] to the question pages in [panel]'s pad answering [asked]. */
internal fun headingLinks(
    lesson: Lesson,
    panel: ScratchPanelState,
    asked: List<Asked>?,
): List<HeadingLink> {
    val headings = lesson.headings
    if (headings.isEmpty()) return emptyList()
    val current = panel.held
    val loaded = current != null && asked != null
    val pages =
        if (current != null) {
            current.revision.let {
                current.pad.ids
                    .mapNotNull { id ->
                        current.pad
                            .question(id)
                            .asked
                            ?.askedId
                            ?.let { id to it }
                    }.toMap()
            }
        } else {
            emptyMap()
        }
    return headings.map { heading ->
        HeadingLink(
            heading = heading,
            questionIds = if (loaded) questionPages(heading, pages, asked) else emptyList(),
            loaded = loaded,
        )
    }
}
