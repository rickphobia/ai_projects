package com.rickphobia.ricknotes.core.scratch

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadingLinksTest {
    private val hour = 60 * 60 * 1000L
    private val minute = 60 * 1000L
    private val p1 = PageId.ofPdfPage(0)
    private val p2 = PageId.ofPdfPage(1)
    private val p3 = PageId.ofPdfPage(2)
    private val order = listOf(p1, p2, p3)

    private fun stroke(
        id: String,
        page: PageId,
        atMs: Long,
    ) = Stroke(
        StrokeId(id),
        page,
        Tool.PEN,
        0xFF000000.toInt(),
        1f,
        atMs,
        listOf(StrokePoint(10f, 10f, 0.5f, 0)),
    )

    private fun lesson(
        id: Long,
        words: String? = null,
        topic: LessonTopic? = null,
        topicNumbers: List<String> = emptyList(),
    ) = Lesson(id, null, null, words, topic = topic, topicNumbers = topicNumbers)

    private fun asked(
        id: Long,
        words: String? = null,
        topicNumbers: List<String> = emptyList(),
    ) = Asked(id, null, null, words, topicNumbers = topicNumbers)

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

    @Test
    fun `headings and topics prefer JSON topicNumbers and prepend missing topic number`() {
        val topic = LessonTopic("8.1.9", 1, 1)
        assertEquals(
            listOf("8.1.9", "8.1.14"),
            lesson(1L, "# 9.9.9 Ignored", topic, listOf("8.1.14")).headings,
        )
        assertEquals(
            listOf("8.1.14", "8.1.9"),
            lesson(1L, "# 9.9.9 Ignored", topic, listOf("8.1.14", "8.1.9")).headings,
        )
        assertEquals(
            listOf("8.1.9", "8.1.14"),
            lesson(1L, "# 8.1.14 Alloys", topic).headings,
        )
        assertEquals(
            listOf("8.1.17"),
            asked(1L, "# Practice Question — Section 9.1", listOf("8.1.17")).topics,
        )
        assertEquals(
            listOf("9.1"),
            asked(1L, "# Practice Question — Section 9.1").topics,
        )
    }

    @Test
    fun `belongs matches exact or dotted child only`() {
        assertTrue(belongs("10.3", "10.3"))
        assertTrue(belongs("10.3", "10.3.4"))
        assertFalse(belongs("8.1.1", "8.1.12"))
        assertFalse(belongs("10.3.4", "10.3"))
    }

    @Test
    fun `questionPages returns sorted question ids matching belongs`() {
        val items =
            listOf(
                asked(100L, topicNumbers = listOf("10.3.4")),
                asked(200L, topicNumbers = listOf("8.1.12")),
                asked(300L, topicNumbers = listOf("10.3")),
            )
        val pages = mapOf(34 to 300L, 12 to 200L, 33 to 100L)
        assertEquals(listOf(33, 34), questionPages("10.3", pages, items))
        assertEquals(emptyList<Int>(), questionPages("8.1.1", pages, items))
    }

    @Test
    fun `notesPage checks matching before newest first, then after oldest first, then last before`() {
        val q = asked(10 * hour, topicNumbers = listOf("8.1.9"))
        val olderMatch = lesson(1 * hour, "# 8.1.9 Older")
        val newerMatch = lesson(5 * hour, "# 8.1.9.1 Newer")
        val afterFirst = lesson(11 * hour, "# 8.1 After")
        val afterSecond = lesson(15 * hour, "# 8.1.9 Later")
        val fallback = lesson(9 * hour, "# Session wrap-up")
        val all = listOf(olderMatch, newerMatch, fallback, afterFirst, afterSecond)

        val sOlder = stroke("s1", p1, 1 * hour + minute)
        val sNewer = stroke("s2", p2, 5 * hour + minute)
        val sAfter1 = stroke("s3", p3, 11 * hour + minute)
        val sAfter2 = stroke("s4", p1, 15 * hour + minute)
        val sFallback = stroke("s5", p2, 9 * hour + minute)

        assertEquals(p2, notesPage(q, all, listOf(sOlder, sNewer, sAfter1, sAfter2, sFallback), order))
        assertEquals(p1, notesPage(q, all, listOf(sOlder, sAfter1, sAfter2, sFallback), order))
        assertEquals(p3, notesPage(q, all, listOf(sAfter1, sAfter2, sFallback), order))
        assertEquals(p1, notesPage(q, all, listOf(sAfter2, sFallback), order))
        assertEquals(p2, notesPage(q, all, listOf(sFallback), order))
        assertNull(notesPage(q, all, emptyList(), order))
    }

    @Test
    fun `notesPage uses 3 hour cap and ignores unheaded lessons inside a headed window`() {
        val headed = lesson(1 * hour, "# 8.1.9 Alloys")
        val check = lesson(2 * hour, "# Your 8.1.9 notes check")
        val nextHeaded = lesson(6 * hour, "# 8.1.10 Ceramics")
        val q = asked(1 * hour + 30 * minute, topicNumbers = listOf("8.1.9"))
        val lessons = listOf(headed, check, nextHeaded)

        val afterCheck = stroke("s1", p2, 2 * hour + 30 * minute)
        val atCap = stroke("s2", p3, 4 * hour)
        assertEquals(p2, notesPage(q, lessons, listOf(afterCheck, atCap), order))
        assertNull(notesPage(q, lessons, listOf(atCap), order))
        // At 5 h the unheaded check at 2 h is the last lesson before it, whose window holds the stroke at 4 h.
        val later = asked(5 * hour, topicNumbers = listOf("8.1.9"))
        assertEquals(p3, notesPage(later, lessons, listOf(atCap), order))

        // An unheaded fallback lesson ends at the next lesson of any kind.
        val unheaded = lesson(1 * hour, "# Session intro")
        val other = lesson(2 * hour, "# 9.1 Other")
        val noTopic = asked(1 * hour + 30 * minute)
        val afterOther = stroke("s3", p3, 2 * hour + 10 * minute)
        assertNull(notesPage(noTopic, listOf(unheaded, other), listOf(afterOther), order))
    }

    @Test
    fun `notesPage picks the page with the most strokes and the earlier page on a tie`() {
        val target = lesson(1 * hour, "# 8.1.9 Alloys")
        val q = asked(2 * hour, topicNumbers = listOf("8.1.9"))
        val tieStrokes =
            listOf(
                stroke("a", p3, 1 * hour + minute),
                stroke("b", p2, 1 * hour + 2 * minute),
            )
        assertEquals(p2, notesPage(q, listOf(target), tieStrokes, order))
        val moreOnP3 = tieStrokes + stroke("c", p3, 1 * hour + 3 * minute)
        assertEquals(p3, notesPage(q, listOf(target), moreOnP3, order))
        // Strokes on pages outside pageOrder are ignored.
        val unknown = stroke("d", PageId("removed"), 1 * hour + 4 * minute)
        assertNull(notesPage(q, listOf(target), listOf(unknown), order))
    }
}
