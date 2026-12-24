package com.rickphobia.ricknotes.core.scratch

/** The student's own words for a Start, as the receiver takes them: one line of plain text. */
object StartWords {
    const val MAX_WORDS = 500
    const val MAX_TITLE = 120

    private val unwanted =
        setOf(CharCategory.CONTROL, CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR)

    /** [typed], or pasted, as the text box keeps it. */
    fun typed(typed: String): String =
        typed.map { if (it.category in unwanted) ' ' else it }.joinToString("").cut(MAX_WORDS)

    /** What goes out for [typed], or null when that is nothing. */
    fun toSend(typed: String): String? = typed(typed).trim().ifEmpty { null }

    /** [text] as an entry's title. */
    fun title(text: String): String = typed(text).trim().cut(MAX_TITLE)

    // Never through the middle of an emoji: half of one is no text.
    private fun String.cut(most: Int): String {
        if (length <= most) return this
        return take(if (this[most - 1].isHighSurrogate()) most - 1 else most)
    }
}
