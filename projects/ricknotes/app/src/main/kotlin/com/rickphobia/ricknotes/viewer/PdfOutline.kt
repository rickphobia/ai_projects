package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.outline.OutlineHeading
import com.rickphobia.ricknotes.logging.AppLog
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import java.io.File
import java.io.IOException

// Deeper than any real book. Past it the outline is damaged, and reading on could overflow the stack.
private const val MAX_DEPTH = 32

/**
 * The headings of [pdf]'s own outline, or none if it has no outline or a broken one, which is logged.
 * Slow on a big PDF: call it off the main thread. The PDF is only read.
 */
@Suppress("TooGenericExceptionCaught")
internal fun readOutline(pdf: File): List<OutlineHeading> =
    try {
        PDDocument.load(pdf, MemoryUsageSetting.setupTempFileOnly()).use { OutlineReader(it).read() }
    } catch (e: IOException) {
        noOutline(pdf, e)
    } catch (e: RuntimeException) {
        // PdfBox reports some broken structures as ClassCastException, IllegalArgumentException and others.
        noOutline(pdf, e)
    }

private fun noOutline(
    pdf: File,
    cause: Exception,
): List<OutlineHeading> {
    AppLog.w("can't read the outline of ${pdf.name}, so its sidebar has no Outline: ${cause.message}", cause)
    return emptyList()
}

/** Where this heading leads in [pages], Inserted pages counted, or null if it leads to none of them. */
internal fun OutlineHeading.indexIn(pages: List<DocumentPage>): Int? =
    pdfPage?.let { target -> pages.indexOfFirst { it.id == PageId.ofPdfPage(target) }.takeIf { it >= 0 } }

private class OutlineReader(
    private val document: PDDocument,
) {
    private val pageNumbers: Map<COSDictionary, Int> by lazy {
        document.pages.withIndex().associate { (index, page) -> page.cosObject to index }
    }
    private val seen = mutableSetOf<COSDictionary>()

    fun read(): List<OutlineHeading> =
        document.documentCatalog.documentOutline
            ?.let { under(it, 0) }
            .orEmpty()

    private fun under(
        node: PDOutlineNode,
        depth: Int,
    ): List<OutlineHeading> {
        if (depth > MAX_DEPTH) throw IOException("its headings are nested over $MAX_DEPTH deep")
        return generateSequence(node.firstChild) { it.nextSibling }
            .map { item ->
                if (!seen.add(item.cosObject)) throw IOException("a heading comes round again")
                OutlineHeading(item.title.orEmpty().trim(), pageOf(item), under(item, depth + 1))
            }.toList()
    }

    // One dead link leaves its heading in the list, leading nowhere; the rest still work. PdfBox
    // reports a page number past the end as an IndexOutOfBoundsException.
    @Suppress("TooGenericExceptionCaught")
    private fun pageOf(item: PDOutlineItem): Int? =
        try {
            item.findDestinationPage(document)?.let { pageNumbers[it.cosObject] }
        } catch (e: IOException) {
            deadLink(e)
        } catch (e: IndexOutOfBoundsException) {
            deadLink(e)
        }

    private fun deadLink(cause: Exception): Int? {
        AppLog.d("an outline heading leads nowhere: ${cause.message}")
        return null
    }
}
