package com.rickphobia.ricknotes.core.inkfile

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId

/**
 * One page of a Document as its Ink file lists it: one of the PDF's own pages, or an Inserted page,
 * which has a [background] and is A4 portrait ([com.rickphobia.ricknotes.core.ink.Paper]).
 */
data class InkPage(
    val id: PageId,
    val background: PageBackground? = null,
) {
    val inserted: Boolean get() = background != null
}

/**
 * Everything an Ink file holds: the PDF's page count when it was saved, the page list, the strokes
 * and the Pictures. The PDF itself is never written to (decision 0003). [notebook] is the
 * background printed into the PDF when the app made it as a Notebook, so Add page can match it;
 * null for every other Document. [hiddenStrokes] are the red strokes the student said are not a
 * mistake, or made red with the Lasso, so no Red mark offers them; an ID may outlive its erased stroke.
 * [chaptersIgnored] isn't in the file: it says why the file's Chapters couldn't be used, so the
 * Notebook reads as one Chapter; null when they could.
 */
data class InkFile(
    val pdfPageCount: Int,
    val pages: List<InkPage>,
    val strokes: List<Stroke>,
    val pictures: List<Picture> = emptyList(),
    val notebook: PageBackground? = null,
    val hiddenStrokes: Set<StrokeId> = emptySet(),
    val chapters: List<Chapter> = emptyList(),
    val chaptersIgnored: String? = null,
) {
    companion object {
        /** A Document nobody has written on yet: one page per PDF page, no strokes and no Pictures. */
        fun empty(pdfPageCount: Int): InkFile = InkFile(pdfPageCount, pdfPages(pdfPageCount), emptyList())

        fun pdfPages(count: Int): List<InkPage> = List(count) { InkPage(PageId.ofPdfPage(it)) }
    }
}

/** An Ink file that can't be read: never overwritten, so the Document opens read-only. */
class InkFileDamaged(
    val fileName: String,
    val reason: String,
    cause: Throwable? = null,
) : Exception("$fileName can't be read ($reason)", cause)

/** A named run of Notebook pages, ending where the next Chapter starts. */
data class Chapter(
    val name: String,
    val firstPage: PageId,
)
