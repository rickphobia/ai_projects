package com.rickphobia.ricknotes.core.outline

import org.junit.Assert.assertEquals
import org.junit.Test

class OutlineTest {
    private val current = OutlineHeading("Current", 1)
    private val voltage = OutlineHeading("Voltage", 2)
    private val basics = OutlineHeading("Basics", 0, listOf(current, voltage))
    private val networks = OutlineHeading("Networks", 5)
    private val outline = listOf(basics, networks)

    private fun titles(unfolded: Set<OutlineHeading>) =
        outlineRows(outline, unfolded).map { "${"-".repeat(it.depth)}${it.heading.title}" }

    @Test
    fun `a heading unfolds to show what is under it, and folds again`() {
        assertEquals(listOf("Basics", "Networks"), titles(emptySet()))
        assertEquals(listOf("Basics", "-Current", "-Voltage", "Networks"), titles(setOf(basics)))
        assertEquals(listOf("Basics", "Networks"), titles(setOf(basics) - basics))
    }

    @Test
    fun `only a heading with others under it folds`() {
        assertEquals(listOf(true, false), outlineRows(outline, emptySet()).map { it.folds })
    }

    @Test
    fun `headings that read the same fold apart`() {
        val first = OutlineHeading("Summary", 1, listOf(OutlineHeading("a", 1)))
        val second = OutlineHeading("Summary", 9, listOf(OutlineHeading("b", 9)))

        assertEquals(
            listOf("Summary", "Summary", "b"),
            outlineRows(listOf(first, second), setOf(second)).map { it.heading.title },
        )
    }

    @Test
    fun `the list starts folded, except under a lone top heading`() {
        assertEquals(emptySet<OutlineHeading>(), unfoldedAtFirst(outline))
        assertEquals(setOf(basics), unfoldedAtFirst(listOf(basics)))
    }
}
