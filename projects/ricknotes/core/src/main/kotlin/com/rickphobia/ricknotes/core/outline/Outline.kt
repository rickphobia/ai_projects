package com.rickphobia.ricknotes.core.outline

/**
 * One heading of a PDF's own outline, with the headings under it. [pdfPage] is the page of the PDF
 * it leads to, counted from 0, or null when it leads nowhere. Two headings may read the same, so
 * they are told apart by identity.
 */
class OutlineHeading(
    val title: String,
    val pdfPage: Int?,
    val children: List<OutlineHeading> = emptyList(),
)

/** [heading] as one line of the list, [depth] headings deep. */
data class OutlineRow(
    val heading: OutlineHeading,
    val depth: Int,
    val unfolded: Boolean,
) {
    val folds: Boolean get() = heading.children.isNotEmpty()
}

/** The lines that show, in order: every top heading, and what is under each of [unfolded]. */
fun outlineRows(
    headings: List<OutlineHeading>,
    unfolded: Set<OutlineHeading>,
    depth: Int = 0,
): List<OutlineRow> =
    headings.flatMap { heading ->
        val open = heading in unfolded
        val under = if (open) outlineRows(heading.children, unfolded, depth + 1) else emptyList()
        listOf(OutlineRow(heading, depth, open)) + under
    }

/** What is unfolded at first: nothing, but a lone top heading (the book's title) would hide the whole list. */
fun unfoldedAtFirst(headings: List<OutlineHeading>): Set<OutlineHeading> = setOfNotNull(headings.singleOrNull())
