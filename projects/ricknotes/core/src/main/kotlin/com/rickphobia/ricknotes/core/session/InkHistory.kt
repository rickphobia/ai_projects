package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.inkfile.Chapter
import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.inkfile.InkPage
import com.rickphobia.ricknotes.core.redink.RedMarks
import java.util.UUID

/**
 * What the changes in an [InkHistory] change: a Document's pages in order, its strokes and Pictures
 * in drawing order, and the red strokes no Red mark offers.
 */
internal class InkContent(
    pages: List<InkPage>,
    strokes: List<Stroke>,
    pictures: List<Picture>,
    var chapters: List<Chapter> = emptyList(),
    var hiddenStrokes: Set<StrokeId> = emptySet(),
) {
    val pages = pages.toMutableList()
    val strokes = strokes.toMutableList()
    val pictures = pictures.toMutableList()
}

/**
 * A Document's pages, strokes and Pictures and the changes made to them, to step back and forward
 * through in one history. It lives only in memory, so it ends with the session. Not thread-safe:
 * the session guards it.
 *
 * One function per kind of change, so like [DocumentSession] it goes past detekt's function count.
 */
@Suppress("TooManyFunctions")
internal class InkHistory(
    private val content: InkContent,
) {
    private val strokeList = content.strokes
    private val undoSteps = ArrayDeque<Change>()
    private val redoSteps = ArrayDeque<Change>()

    val chapters: List<Chapter> get() = content.chapters
    val pages: List<InkPage> get() = content.pages.toList()
    val strokes: List<Stroke> get() = strokeList.toList()
    val pictures: List<Picture> get() = content.pictures.toList()
    val hiddenStrokes: Set<StrokeId> get() = content.hiddenStrokes
    val canUndo: Boolean get() = undoSteps.isNotEmpty()
    val canRedo: Boolean get() = redoSteps.isNotEmpty()

    fun add(stroke: Stroke): Boolean = make(Change.Added(stroke))

    /**
     * Puts [page], with [picture] on it if there is one, right after the last of [after]; false, and no
     * undo step, if none of them is here.
     */
    fun insertPage(
        page: InkPage,
        after: Set<PageId>,
        picture: Picture? = null,
    ): Boolean {
        val index = content.pages.indexOfLast { it.id in after }
        return index >= 0 && make(Change.PageInserted(IndexedValue(index + 1, page), picture))
    }

    fun addChapter(page: InkPage): Boolean {
        val names = chapters.map { it.name }.toSet()
        val number = generateSequence(1) { it + 1 }.first { "Chapter $it" !in names }
        val insert = Change.PageInserted(IndexedValue(content.pages.size, page))
        return make(Change.ChaptersChanged(insert, chapters, chapters + Chapter("Chapter $number", page.id)))
    }

    /** False, and no undo step, for a blank [name], an unknown Chapter or the name it has already. */
    fun renameChapter(
        firstPage: PageId,
        name: String,
    ): Boolean {
        if (name.isBlank()) return false
        val renamed = chapters.map { if (it.firstPage == firstPage) it.copy(name = name) else it }
        return renamed != chapters && make(Change.ChaptersChanged(null, chapters, renamed))
    }

    fun hasInk(id: PageId): Boolean = strokeList.any { it.pageId == id } || content.pictures.any { it.pageId == id }

    /**
     * Takes the Inserted page [id] out with its strokes and Pictures; false, and no undo step, if it
     * isn't here. A PDF's own page can't be removed.
     */
    fun removePage(id: PageId): Boolean {
        val page = content.pages.withIndex().firstOrNull { it.value.id == id } ?: return false
        require(page.value.inserted) { "page ${id.value} is one of the PDF's own" }
        val strokes = strokeList.withIndex().filter { it.value.pageId == id }
        val pictures = content.pictures.withIndex().filter { it.value.pageId == id }
        val removal = Change.PageRemoved(page, strokes, pictures)
        val chapter = chapters.firstOrNull { it.firstPage == id }
        val next = content.pages.getOrNull(page.index + 1)
        return when {
            chapter == null -> {
                make(removal)
            }

            next == null || chapters.any { it.firstPage == next.id } -> {
                false
            }

            else -> {
                val promoted = chapters.map { if (it == chapter) it.copy(firstPage = next.id) else it }
                make(Change.ChaptersChanged(removal, chapters, promoted))
            }
        }
    }

    /** False, and no undo step, if the page [picture] goes on isn't here. */
    fun place(picture: Picture): Boolean = content.pages.any { it.id == picture.pageId } && make(Change.Placed(picture))

    /** False, and no undo step, if the Picture isn't here or is at [frame] already. */
    fun reframe(
        id: PictureId,
        frame: PictureFrame,
    ): Boolean {
        val before = content.pictures.firstOrNull { it.id == id } ?: return false
        val after = before.copy(left = frame.left, top = frame.top, widthPt = frame.widthPt, heightPt = frame.heightPt)
        return after != before && make(Change.Reframed(before, after))
    }

    /** False, and no undo step, if the Picture isn't here. */
    fun delete(id: PictureId): Boolean {
        val deleted = content.pictures.withIndex().firstOrNull { it.value.id == id } ?: return false
        return make(Change.Deleted(deleted))
    }

    /** False, and no undo step, if none of [ids] is here. */
    fun erase(ids: Set<StrokeId>): Boolean {
        val erased = strokeList.withIndex().filter { it.value.id in ids }
        return erased.isNotEmpty() && make(Change.Erased(erased))
    }

    /**
     * False, and no undo step, if none of [ids] is here or [edit] changes nothing. A stroke made red
     * wasn't written as a mistake, so it is hidden from the Red marks.
     */
    fun edit(
        ids: Set<StrokeId>,
        edit: StrokeEdit,
    ): Boolean {
        val before = strokeList.filter { it.id in ids }
        val after = before.map(edit::applyTo)
        val madeRed = RedMarks.redInk(after) - RedMarks.redInk(before).toSet() - hiddenStrokes
        return after != before && make(Change.Edited(before, after, madeRed.toSet()))
    }

    /** Not an undo step. False if [ids] are all hidden already. */
    fun hide(ids: Set<StrokeId>): Boolean {
        if (hiddenStrokes.containsAll(ids)) return false
        content.hiddenStrokes += ids
        return true
    }

    fun undo(): Boolean {
        val change = undoSteps.removeLastOrNull() ?: return false
        change.undo(content)
        redoSteps.add(change)
        return true
    }

    fun redo(): Boolean {
        val change = redoSteps.removeLastOrNull() ?: return false
        change.apply(content)
        undoSteps.add(change)
        return true
    }

    private fun make(change: Change): Boolean {
        change.apply(content)
        undoSteps.add(change)
        redoSteps.clear()
        return true
    }
}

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
): InkFile =
    original.copy(
        pdfPageCount = pageCount,
        pages = pages,
        strokes = strokes,
        pictures = pictures,
        hiddenStrokes = hiddenStrokes,
        chapters = if (original.chapters.isEmpty() && isUnsplit) emptyList() else chapters,
    )
