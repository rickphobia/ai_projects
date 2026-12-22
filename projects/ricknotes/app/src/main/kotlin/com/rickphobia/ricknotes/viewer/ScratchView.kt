package com.rickphobia.ricknotes.viewer

/** How a Document's scratch panel was left: [open] or folded, on which [question], scrolled how far. */
data class ScratchView(
    val open: Boolean,
    val question: Int,
    val scrollPt: Float,
) {
    fun encode(): String = listOf(open, question, scrollPt).joinToString(SEPARATOR)

    companion object {
        private const val SEPARATOR = ";"
        private const val PARTS = 3

        /** The view [encode] wrote, or null if [text] isn't one. */
        fun decode(text: String): ScratchView? {
            val parts = text.split(SEPARATOR).takeIf { it.size == PARTS } ?: return null
            val open = parts[0].toBooleanStrictOrNull()
            val question = parts[1].toIntOrNull()?.takeIf { it >= 0 }
            val scroll = parts[2].toFloatOrNull()?.takeIf { it.isFinite() && it >= 0 }
            return if (open != null && question != null && scroll != null) ScratchView(open, question, scroll) else null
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
