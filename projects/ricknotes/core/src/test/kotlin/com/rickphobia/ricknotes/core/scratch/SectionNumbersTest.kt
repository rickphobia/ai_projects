package com.rickphobia.ricknotes.core.scratch

import org.junit.Assert.assertEquals
import org.junit.Test

class SectionNumbersTest {
    @Test
    fun `lesson sectionNumbers parses LaTeX headings, ranges, and and ampersands`() {
        val latex = """# $\textcolor{#d32f2f}{\textsf{8.1.9, 8.1.14, 8.1.15 Specialty \& Non-Ferrous Alloys}}$"""
        assertEquals(listOf("8.1.9", "8.1.14", "8.1.15"), sectionNumbers(latex, atStart = true))
        assertEquals(listOf("7.2.2", "7.2.3", "7.2.4"), sectionNumbers("# 7.2.2–7.2.4 Steels", atStart = true))
        assertEquals(listOf("7.2.2", "7.2.3", "7.2.4"), sectionNumbers("# 7.2.2-7.2.4 Steels", atStart = true))
        assertEquals(listOf("7.2.2", "7.3.1"), sectionNumbers("# 7.2.2–7.3.1 Cross parent", atStart = true))
        assertEquals(listOf("6.2", "6.4"), sectionNumbers("# 6.2 and 6.4 Diffusion", atStart = true))
        assertEquals(listOf("7.3.3", "7.3.6"), sectionNumbers("""# 7.3.3 \& 7.3.6 Defects""", atStart = true))
    }

    @Test
    fun `lesson titles without a leading section run give none`() {
        val none =
            listOf(
                "# Lesson 3: Alloys",
                "# Your 10.5 notes check",
                "# Session wrap-up (Tue 29 Dec, 00:16)",
                "No heading line 8.1.9 here",
                null,
            )
        for (text in none) {
            assertEquals(text, emptyList<String>(), sectionNumbers(text, atStart = true))
        }
    }

    @Test
    fun `asked sectionNumbers matches only after Section or Ch headings`() {
        assertEquals(
            listOf("8.1.17", "8.1.18"),
            sectionNumbers("# Practice Question — Sections 8.1.17 & 8.1.18", atStart = false),
        )
        assertEquals(
            listOf("9.2.1", "9.2.2", "9.2.3", "9.2.4", "9.2.5", "9.2.6"),
            sectionNumbers("# Practice Question (Ch 9: 9.2.1–9.2.6)", atStart = false),
        )
        assertEquals(
            listOf("8.1.9"),
            sectionNumbers("# Practice Question — Section 8.1.9\n\nFind the strain at 0.25 mm", atStart = false),
        )
        assertEquals(emptyList<String>(), sectionNumbers("# 6.2 mm bolt", atStart = false))
        assertEquals(emptyList<String>(), sectionNumbers("# Find the strain at 0.25 mm", atStart = false))
    }
}
