package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.inkfile.InkPage
import com.rickphobia.ricknotes.core.scratch.Asked
import com.rickphobia.ricknotes.core.scratch.AskedLink
import com.rickphobia.ricknotes.core.scratch.Lesson
import com.rickphobia.ricknotes.core.scratch.Lessons
import com.rickphobia.ricknotes.core.session.DocumentSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

internal class HeadingLinksAppTest : AskedStateSetup() {
    private val p1 = PageId.ofPdfPage(0)
    private val p2 = PageId.ofPdfPage(1)

    private fun lesson(
        id: Long,
        words: String,
    ) = Lesson(id, null, null, words)

    private fun askedItem(
        id: Long,
        topics: List<String>,
    ) = Asked(id, null, null, null, topicNumbers = topics)

    private fun snapshot(
        strokes: List<Stroke>,
        pages: List<PageId> = listOf(p1, p2),
    ) = DocumentSnapshot(pages.size, pages.map { InkPage(it) }, strokes, emptyList(), false, false)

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
        listOf(StrokePoint(5f, 5f, 0.5f, 0)),
    )

    @Test
    fun `headingLinks distinguishes loading from empty and follows pad changes`() =
        open {
            val l = lesson(FIRST, "# 8.1.9, 8.1.10 Alloys")
            val q1 = askedItem(100L, listOf("8.1.9"))
            val q2 = askedItem(200L, listOf("8.1.9"))

            val loading = headingLinks(l, panel, asked = null)
            assertEquals(listOf(false, false), loading.map { it.loaded })
            assertEquals(listOf(emptyList<Int>(), emptyList()), loading.map { it.questionIds })

            val none = headingLinks(l, panel, asked = listOf(q1, q2))
            assertEquals(listOf(true, true), none.map { it.loaded })
            assertEquals(listOf(emptyList<Int>(), emptyList()), none.map { it.questionIds })

            assertEquals(emptyList<HeadingLink>(), headingLinks(lesson(SECOND, "# Session wrap-up"), panel, listOf(q1)))

            panel.showAsked(AskedLink(100L, 120f))
            pad.write(panel.selected)
            panel.showAsked(AskedLink(200L, 120f))
            val linked = headingLinks(l, panel, asked = listOf(q1, q2))
            assertEquals(listOf(1, 2), linked[0].questionIds)
            assertEquals(emptyList<Int>(), linked[1].questionIds)
        }

    @Test
    fun `NotesLookup folds scratch only when AI panel is on`() =
        open {
            val pdf = File(temp.root, "Week 1.pdf")
            File(temp.root, "Week 1.pdf.scratch/lessons").apply { mkdirs() }.let { dir ->
                File(dir, "$FIRST.md").writeText("# 8.1.9 Alloys")
            }
            val question = askedItem(FIRST + 1000L, listOf("8.1.9"))
            val jumped = mutableListOf<PageId>()
            val logs = mutableListOf<String>()
            var missing = 0
            val lookup =
                NotesLookup(
                    lessons = Lessons(pdf.toPath()),
                    asked = { question },
                    snapshot = { snapshot(listOf(stroke("s1", p2, FIRST + 500L))) },
                    jump = jumped::add,
                    notFound = { missing++ },
                    log = { text, _ -> logs += text },
                )

            // AI panel off: scratch stays open while the page jumps.
            panel.open()
            lookup.open(question.id, 1, panel)
            assertTrue(panel.expanded)
            assertEquals(listOf(p2), jumped)
            assertEquals(0, missing)

            // AI panel on: scratch folds so the page takes its place.
            panel.toggleAi()
            panel.open()
            lookup.open(question.id, 1, panel)
            assertFalse(panel.expanded)
            assertEquals(listOf(p2, p2), jumped)
            assertTrue(logs.all { "Alloys" !in it })
            assertTrue(logs.any { "page 2 of 2" in it })
        }

    @Test
    fun `NotesLookup reports missing notes and IO failures without folding or jumping`() =
        open {
            val pdf = File(temp.root, "Week 1.pdf")
            val jumped = mutableListOf<PageId>()
            val logs = mutableListOf<String>()
            var missing = 0
            val emptyLookup =
                NotesLookup(
                    lessons = Lessons(pdf.toPath()),
                    asked = { askedItem(FIRST, listOf("8.1.9")) },
                    snapshot = { snapshot(emptyList()) },
                    jump = jumped::add,
                    notFound = { missing++ },
                    log = { text, _ -> logs += text },
                )
            panel.toggleAi()
            panel.open()
            emptyLookup.open(FIRST, 3, panel)
            assertTrue(panel.expanded)
            assertTrue(jumped.isEmpty())
            assertEquals(1, missing)

            val failingLookup =
                NotesLookup(
                    lessons = Lessons(pdf.toPath()),
                    asked = { throw IOException("disk error") },
                    snapshot = { snapshot(emptyList()) },
                    jump = jumped::add,
                    notFound = { missing++ },
                    log = { text, _ -> logs += text },
                )
            failingLookup.open(FIRST, 3, panel)
            assertTrue(panel.expanded)
            assertTrue(jumped.isEmpty())
            assertEquals(2, missing)
            assertTrue(logs.any { "Q3" in it })
        }
}
