package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.inkfile.Chapter
import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.inkfile.InkPage
import java.util.UUID

/** An Inserted page's ID starts with "inserted-", so it never clashes with a PDF page's `pdf-<number>`. */
internal fun newInkPage(background: PageBackground) = InkPage(PageId("inserted-${UUID.randomUUID()}"), background)

// What a Notebook's one Chapter is called until it is renamed.
private const val ONLY_CHAPTER = "Chapter 1"

/** Include new PDF pages on reopen. A Notebook written before Chapters starts as one run. */
internal fun InkFile.history(pageCount: Int): InkHistory {
    val all = pages + InkFile.pdfPages(pageCount).filter { it !in pages }
    val unsplit = notebook != null && all.isNotEmpty() && chapters.isEmpty()
    val starts = if (unsplit) listOf(Chapter(ONLY_CHAPTER, all.first().id)) else chapters
    return InkHistory(InkContent(all, strokes, pictures, starts, hiddenStrokes))
}

private val InkHistory.isUnsplit get() = chapters.singleOrNull()?.name == ONLY_CHAPTER

/**
 * Leave the field absent on a Notebook that has none and is still one unnamed Chapter, also after
 * undoing its first split or a new name.
 */
internal fun InkHistory.saved(
    original: InkFile,
    pageCount: Int,
    held: HeldInk = HeldInk(),
): InkFile =
    original.copy(
        pdfPageCount = pageCount,
        pages = pages,
        // A page removed since can't hold any.
        strokes = pages.map { it.id }.let { here -> held.strokes.with(strokes).filter { it.pageId in here } },
        pictures = pages.map { it.id }.let { here -> held.pictures.with(pictures).filter { it.pageId in here } },
        hiddenStrokes = hiddenStrokes,
        chapters = if (original.chapters.isEmpty() && isUnsplit) emptyList() else chapters,
    )
