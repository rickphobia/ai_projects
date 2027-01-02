package com.rickphobia.ricknotes.core.scratch

private const val MAX_RANGE_SPAN = 50

private const val NUM = """(?<![\d.])[1-9]\d?(?:\.\d{1,2})+(?!\d|\.\d)"""
private const val PART = """$NUM(?:\s*[–-]\s*$NUM)?"""
private const val SEP = """\s*(?:,\s*(?:(?i:and)\b|&)?|&|(?i:\band\b))\s*"""
private const val RUN = """$PART(?:$SEP$PART)*"""

private val LATEX_COLOR = Regex("""\\textcolor\{[^}]*\}""")
private val LATEX_TEXTSF = Regex("""\\textsf\b""")
private val WHITESPACE = Regex("""\s+""")
private val START_RUN = Regex("^$RUN")
private val ASKED_RUN = Regex("""(?i:\b(?:sections?:?|ch\s+\d+:))\s+($RUN)""")
private val PART_MATCH = Regex(PART)
private val RANGE_DASH = Regex("""[–-]""")

/**
 * Dotted section numbers in the first markdown heading of [text], with same-parent ranges such as
 * `7.2.2–7.2.4` expanded. When [atStart] is true (a Lesson), only a run at the start of the title
 * counts; when false (an asked question), only runs after `Section`/`Sections` or `Ch <number>:`.
 */
fun sectionNumbers(
    text: String?,
    atStart: Boolean,
): List<String> {
    val title = cleanHeading(text) ?: return emptyList()
    val runs =
        if (atStart) {
            listOfNotNull(START_RUN.find(title)?.value)
        } else {
            ASKED_RUN.findAll(title).map { it.groupValues[1] }.toList()
        }
    return runs
        .flatMap { run -> PART_MATCH.findAll(run).flatMap { expandPart(it.value) }.toList() }
        .distinct()
}

private fun cleanHeading(text: String?): String? {
    val line =
        text
            ?.lineSequence()
            ?.firstOrNull { it.trimStart().startsWith("#") }
            ?.trimStart()
            ?.trimStart('#')
            ?: return null
    return line
        .replace(LATEX_COLOR, "")
        .replace(LATEX_TEXTSF, "")
        .replace("""\&""", "&")
        .replace("$", "")
        .replace("{", "")
        .replace("}", "")
        .replace(WHITESPACE, " ")
        .trim()
}

private fun expandPart(part: String): List<String> {
    val ends = RANGE_DASH.split(part, limit = 2).map { it.trim() }
    if (ends.size != 2) return listOf(ends[0])
    val (from, to) = ends
    val fromDot = from.lastIndexOf('.')
    val toDot = to.lastIndexOf('.')
    val sameParent = fromDot > 0 && fromDot == toDot && from.substring(0, fromDot) == to.substring(0, toDot)
    val start = if (sameParent) from.substring(fromDot + 1).toIntOrNull() else null
    val end = if (sameParent) to.substring(toDot + 1).toIntOrNull() else null
    val range = if (start != null && end != null) validRange(start, end) else null
    return if (range != null) {
        val parent = from.substring(0, fromDot)
        range.map { "$parent.$it" }
    } else {
        ends
    }
}

private fun validRange(
    start: Int,
    end: Int,
): IntRange? = (start..end).takeIf { start <= end && end - start <= MAX_RANGE_SPAN }
