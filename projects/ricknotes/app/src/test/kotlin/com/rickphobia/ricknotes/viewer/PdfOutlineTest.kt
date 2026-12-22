package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.inkfile.InkPage
import com.rickphobia.ricknotes.core.outline.OutlineHeading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PdfOutlineTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `a two-level outline is read with the page of each heading`() {
        val outline =
            pdf(
                "5 0 obj <</Type/Outlines/First 6 0 R/Last 8 0 R>> endobj",
                "6 0 obj <</Title(Basics)/Parent 5 0 R/Next 8 0 R/First 7 0 R/Last 7 0 R/Dest[3 0 R/Fit]>> endobj",
                "7 0 obj <</Title(Voltage)/Parent 6 0 R/A<</S/GoTo/D[4 0 R/XYZ 0 0 0]>>>> endobj",
                "8 0 obj <</Title(Networks)/Parent 5 0 R/Prev 6 0 R/Dest[9 0 R/Fit]>> endobj",
            )

        assertEquals(listOf("Basics 0", "-Voltage 1", "Networks 2"), lines(readOutline(outline)))
    }

    @Test
    fun `a heading with a dead link stays, leading nowhere`() {
        val outline =
            pdf(
                "5 0 obj <</Type/Outlines/First 6 0 R/Last 7 0 R>> endobj",
                "6 0 obj <</Title(Gone)/Parent 5 0 R/Next 7 0 R/Dest[99/Fit]>> endobj",
                "7 0 obj <</Title(Here)/Parent 5 0 R/Prev 6 0 R/Dest[4 0 R/Fit]>> endobj",
            )

        assertEquals(listOf("Gone null", "Here 1"), lines(readOutline(outline)))
    }

    @Test
    fun `a PDF without an outline has no headings`() {
        assertEquals(emptyList<OutlineHeading>(), readOutline(pdf()))
    }

    @Test
    fun `a broken outline has no headings`() {
        val goesRound =
            pdf(
                "5 0 obj <</Type/Outlines/First 6 0 R/Last 7 0 R>> endobj",
                "6 0 obj <</Title(One)/Parent 5 0 R/Next 7 0 R>> endobj",
                "7 0 obj <</Title(Two)/Parent 5 0 R/Next 6 0 R>> endobj",
            )
        val insideItself =
            pdf(
                "5 0 obj <</Type/Outlines/First 6 0 R/Last 6 0 R>> endobj",
                "6 0 obj <</Title(One)/Parent 5 0 R/First 6 0 R/Last 6 0 R>> endobj",
            )
        val notAPdf = folder.newFile().apply { writeText("not a PDF") }

        assertEquals(
            List(3) { emptyList<OutlineHeading>() },
            listOf(goesRound, insideItself, notAPdf).map(::readOutline),
        )
    }

    @Test
    fun `a heading leads to its page with Inserted pages counted`() {
        val pdf = InkFile.pdfPages(3)
        val lined = InkPage(PageId("inserted-1"), PageBackground.LINED)
        val pages = documentPages(listOf(pdf[0], lined, pdf[1], pdf[2]), List(3) { PageSize(595, 842) })

        assertEquals(2, OutlineHeading("Voltage", 1).indexIn(pages))
        assertEquals(PageId.ofPdfPage(1), pages[2].id)
        assertNull(OutlineHeading("Gone", 7).indexIn(pages))
        assertNull(OutlineHeading("Part one", null).indexIn(pages))
    }

    private fun lines(
        headings: List<OutlineHeading>,
        indent: String = "",
    ): List<String> = headings.flatMap { listOf("$indent${it.title} ${it.pdfPage}") + lines(it.children, "$indent-") }

    /** A three-page PDF (objects 3, 4 and 9) whose outline is object 5 of [outline]. */
    private fun pdf(vararg outline: String): File {
        val page = "<</Type/Page/Parent 2 0 R/MediaBox[0 0 200 200]>> endobj"
        val catalog = if (outline.isEmpty()) "" else "/Outlines 5 0 R"
        val objects =
            listOf(
                "1 0 obj <</Type/Catalog/Pages 2 0 R$catalog>> endobj",
                "2 0 obj <</Type/Pages/Kids[3 0 R 4 0 R 9 0 R]/Count 3>> endobj",
                "3 0 obj $page",
                "4 0 obj $page",
                "9 0 obj $page",
            ) + outline
        // Without a cross-reference table: PdfBox finds the objects itself, so none is counted by hand.
        val text = (listOf("%PDF-1.4") + objects + "trailer <</Root 1 0 R/Size 10>>" + "%%EOF").joinToString("\n")
        return folder.newFile().apply { writeText(text) }
    }
}
