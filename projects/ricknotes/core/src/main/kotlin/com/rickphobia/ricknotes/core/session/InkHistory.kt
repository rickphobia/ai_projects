package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.inkfile.Chapter
import com.rickphobia.ricknotes.core.inkfile.InkPage
import com.rickphobia.ricknotes.core.redink.RedMarks

/**
 * A Document's pages, strokes and Pictures and the changes made to them, to step back and forward
 * through in one history. It lives only in memory, so it ends with the session. Not thread-safe:
 * the session guards it.
 *
 * One function per kind of change, so like [DocumentSession] it goes past detekt's function count.
 */
@Suppress("TooManyFunctions")
internal class InkHistory(
    internal val content: InkContent,
) {
    private val strokeList = content.strokes
    internal val undoSteps = ArrayDeque<Change>()
    internal val redoSteps = ArrayDeque<Change>()

    val chapters: List<Chapter> get() = content.chapters
    val pages: List<InkPage> get() = content.pages.toList()
    val strokes: List<Stroke> get() = strokeList.toList()
    val pictures: List<Picture> get() = content.pictures.toList()
    val hiddenStrokes: Set<StrokeId> get() = content.hiddenStrokes
    val canUndo: Boolean get() = undoSteps.isNotEmpty()

    /** What an Undo takes back, and a Redo makes again. */
    val lastStep: Change? get() = undoSteps.lastOrNull()
    val nextStep: Change? get() = redoSteps.lastOrNull()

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
        val removal = removalOf(page)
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
        val erased = erasure(InkIds(ids))
        return erased.erased.isNotEmpty() && make(erased)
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

    /**
     * Moves the strokes and Pictures of [ids] that are here with [landing], keeping their IDs, times,
     * drawing order and [hiddenStrokes]. False, and no undo step, if the page isn't here, nothing of
     * [ids] is here, or nothing would change.
     */
    fun relocate(
        ids: InkIds,
        landing: InkLanding,
    ): Boolean {
        val before = piece(ids)
        val after = InkPiece(before.strokes.map(landing::applyTo), before.pictures.map(landing::applyTo))
        if (before.isEmpty || !havePagesOf(after)) return false
        return after != before && make(Change.Relocated(before, after))
    }

    /**
     * Puts [piece] on its page, and takes [cut] off this history's pages in the same step. As [half]
     * of a Cut, the other half is made on the side it came from. False, and no undo step, if the page
     * isn't here.
     */
    fun paste(
        piece: InkPiece,
        cut: InkIds? = null,
        half: PastedCut? = null,
    ): Boolean {
        val pasted = Change.Pasted(piece, RedMarks.redInk(piece.strokes).toSet())
        return havePagesOf(piece) &&
            make(
                when {
                    half != null -> Change.Half(pasted, half, piece)
                    cut != null -> Change.Moved(erasure(cut), pasted)
                    else -> pasted
                },
            )
    }

    /** This side's half of [cut]. */
    fun cutAway(
        ids: InkIds,
        cut: PastedCut,
    ): Boolean {
        val erased = erasure(ids)
        return make(Change.Half(erased, cut, erased.piece))
    }

    private fun erasure(ids: InkIds) =
        Change.Erased(
            strokeList.withIndex().filter { it.value.id in ids.strokes },
            content.pictures.withIndex().filter { it.value.id in ids.pictures },
        )

    // Ink on a page that isn't here would make the whole Ink file unreadable.
    internal fun havePagesOf(piece: InkPiece): Boolean = content.pages.map { it.id }.containsAll(piece.pageIds)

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
        val change = redoSteps.removeLastOrNull()?.forRedo() ?: return false
        change.apply(content)
        undoSteps.add(change)
        return true
    }

    // Undo on the other side of a Cut may have dropped a move or erasure since the first removal.
    private fun Change.forRedo(): Change =
        when (this) {
            is Change.PageRemoved -> removalOf(removed)
            is Change.ChaptersChanged -> copy(page = page?.forRedo())
            else -> this
        }

    private fun removalOf(page: IndexedValue<InkPage>) =
        Change.PageRemoved(
            page,
            strokeList.withIndex().filter { it.value.pageId == page.value.id },
            content.pictures.withIndex().filter { it.value.pageId == page.value.id },
        )

    private fun make(change: Change): Boolean {
        change.apply(content)
        undoSteps.add(change)
        redoSteps.clear()
        return true
    }
}
