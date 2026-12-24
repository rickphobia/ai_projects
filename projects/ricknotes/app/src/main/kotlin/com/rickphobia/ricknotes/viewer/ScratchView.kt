package com.rickphobia.ricknotes.viewer

/**
 * How a Document's scratch panel was left: [open] or folded, on which [question], at which [place] of it,
 * and whether the AI panel was on beside it ([aiOpen]).
 */
data class ScratchView(
    val open: Boolean,
    val question: Int,
    val place: QuestionPlace = QuestionPlace(),
    val aiOpen: Boolean = false,
) {
    fun encode(): String = listOf(open, question, place.topPt, aiOpen, place.leftPt, place.zoom).joinToString(SEPARATOR)

    companion object {
        private const val SEPARATOR = ";"
        private const val PARTS = 6

        // What an older app left out at the end: before the zoom there were four parts, before the AI panel three.
        private val newerParts = listOf("false", "0.0", "1.0")
        private const val OLDEST_PARTS = 3

        /** The view [encode] wrote, or null if [text] isn't one. */
        fun decode(text: String): ScratchView? {
            val written = text.split(SEPARATOR)
            if (written.size !in listOf(OLDEST_PARTS, OLDEST_PARTS + 1, PARTS)) return null
            return of(written + newerParts.drop(written.size - OLDEST_PARTS))
        }

        private fun of(parts: List<String>): ScratchView? {
            val (open, question, top) = parts
            val (aiOpen, left, zoom) = parts.drop(OLDEST_PARTS)
            val place = QuestionPlace.of(top.orNaN(), left.orNaN(), zoom.orNaN())
            val isOpen = open.toBooleanStrictOrNull()
            val number = question.toIntOrNull()?.takeIf { it >= 0 }
            val isAiOpen = aiOpen.toBooleanStrictOrNull()
            if (isOpen == null || number == null || isAiOpen == null) return null
            return place?.let { ScratchView(isOpen, number, it, isAiOpen) }
        }

        private fun String.orNaN() = toFloatOrNull() ?: Float.NaN
    }
}

/** Where each Document's [ScratchView] in each Pane is kept, by the PDF's path. None: never opened there. */
interface ScratchViews {
    fun load(
        documentPath: String,
        pane: Int,
    ): ScratchView?

    fun save(
        documentPath: String,
        pane: Int,
        view: ScratchView,
    )
}

/** Beside the AI panel only one side shows: from now on that is the page of the Document, in both Panes. */
internal fun ScratchViews.showPage(documentPath: String) {
    for (pane in 0..1) {
        val view = load(documentPath, pane)?.takeIf { it.aiOpen && it.open } ?: continue
        save(documentPath, pane, view.copy(open = false))
    }
}
