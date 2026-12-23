package com.rickphobia.ricknotes.viewer

/**
 * How a Document's scratch panel was left: [open] or folded, on which [question], scrolled how far, and
 * whether the AI panel was on beside it ([aiOpen]).
 */
data class ScratchView(
    val open: Boolean,
    val question: Int,
    val scrollPt: Float,
    val aiOpen: Boolean = false,
) {
    fun encode(): String = listOf(open, question, scrollPt, aiOpen).joinToString(SEPARATOR)

    companion object {
        private const val SEPARATOR = ";"
        private const val PARTS = 4

        /** The view [encode] wrote, or null if [text] isn't one. */
        fun decode(text: String): ScratchView? {
            // Before the AI panel there were three parts.
            val parts = text.split(SEPARATOR).let { if (it.size == PARTS - 1) it + "false" else it }
            if (parts.size != PARTS) return null
            val open = parts[0].toBooleanStrictOrNull()
            val question = parts[1].toIntOrNull()?.takeIf { it >= 0 }
            val scroll = parts[2].toFloatOrNull()?.takeIf { it.isFinite() && it >= 0 }
            val view =
                if (open != null && question != null &&
                    scroll != null
                ) {
                    ScratchView(open, question, scroll)
                } else {
                    null
                }
            return parts.last().toBooleanStrictOrNull()?.let { view?.copy(aiOpen = it) }
        }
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
