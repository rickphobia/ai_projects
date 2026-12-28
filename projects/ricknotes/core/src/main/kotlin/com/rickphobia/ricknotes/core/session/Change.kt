package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.inkfile.Chapter
import com.rickphobia.ricknotes.core.inkfile.InkPage

/** One undo step: a change to a Document's pages, strokes or Pictures that can be made and taken back. */
internal sealed interface Change {
    fun apply(content: InkContent)

    fun undo(content: InkContent)

    /** A rename, or a boundary change together with its page edit. */
    data class ChaptersChanged(
        val page: Change?,
        val before: List<Chapter>,
        val after: List<Chapter>,
    ) : Change {
        override fun apply(content: InkContent) {
            page?.apply(content)
            content.chapters = after
        }

        override fun undo(content: InkContent) {
            page?.undo(content)
            content.chapters = before
        }
    }

    /** [inserted] holds the new page with the place it goes in the page list, and [picture] what it comes with. */
    data class PageInserted(
        val inserted: IndexedValue<InkPage>,
        val picture: Picture? = null,
    ) : Change {
        override fun apply(content: InkContent) {
            val pages = content.pages
            pages.add(inserted.index.coerceAtMost(pages.size), inserted.value)
            picture?.let(content.pictures::add)
        }

        override fun undo(content: InkContent) {
            content.pages.removeAll { it.id == inserted.value.id }
            content.pictures.removeAll { it.id == picture?.id }
        }
    }

    /**
     * An Inserted page taken out with its [strokes] and [pictures], each with its place in its list,
     * so undo brings the page and everything on it back exactly where it was.
     */
    data class PageRemoved(
        val removed: IndexedValue<InkPage>,
        val strokes: List<IndexedValue<Stroke>>,
        val pictures: List<IndexedValue<Picture>>,
    ) : Change {
        override fun apply(content: InkContent) {
            val id = removed.value.id
            content.pages.removeAll { it.id == id }
            content.strokes.removeAll { it.pageId == id }
            content.pictures.removeAll { it.pageId == id }
        }

        override fun undo(content: InkContent) {
            content.pages.putBack(listOf(removed))
            content.strokes.putBack(strokes)
            content.pictures.putBack(pictures)
        }
    }

    data class Added(
        val stroke: Stroke,
    ) : Change {
        override fun apply(content: InkContent) {
            content.strokes.add(stroke)
        }

        override fun undo(content: InkContent) {
            content.strokes.removeAll { it.id == stroke.id }
        }
    }

    /** Undo takes the Picture off the page but leaves its image in `.assets`, so redo can put it back. */
    data class Placed(
        val picture: Picture,
    ) : Change {
        override fun apply(content: InkContent) {
            content.pictures.add(picture)
        }

        override fun undo(content: InkContent) {
            content.pictures.removeAll { it.id == picture.id }
        }
    }

    /** [before] and [after] are the same Picture before and after a move or resize. */
    data class Reframed(
        val before: Picture,
        val after: Picture,
    ) : Change {
        override fun apply(content: InkContent) = content.pictures.replaceAll { if (it.id == before.id) after else it }

        override fun undo(content: InkContent) = content.pictures.replaceAll { if (it.id == after.id) before else it }
    }

    /**
     * [deleted] holds the Picture with its place in the list, so undo puts it back in the same
     * drawing order. Its image stays in `.assets`.
     */
    data class Deleted(
        val deleted: IndexedValue<Picture>,
    ) : Change {
        override fun apply(content: InkContent) {
            content.pictures.removeAll { it.id == deleted.value.id }
        }

        override fun undo(content: InkContent) {
            val pictures = content.pictures
            pictures.add(deleted.index.coerceAtMost(pictures.size), deleted.value)
        }
    }

    /** Each stroke, and each Picture cut with them, with its place in its list, so undo puts it back where it was. */
    data class Erased(
        val erased: List<IndexedValue<Stroke>>,
        val pictures: List<IndexedValue<Picture>> = emptyList(),
    ) : Change {
        val piece get() = InkPiece(erased.map { it.value }, pictures.map { it.value })

        override fun apply(content: InkContent) = content.remove(piece.ids)

        override fun undo(content: InkContent) {
            content.strokes.putBack(erased)
            content.pictures.putBack(pictures)
        }
    }

    /** New ink, a copy of other ink. [hidden] are its red strokes: they weren't written here as a mistake. */
    data class Pasted(
        val piece: InkPiece,
        val hidden: Set<StrokeId>,
    ) : Change {
        override fun apply(content: InkContent) {
            content.strokes.addAll(piece.strokes)
            content.pictures.addAll(piece.pictures)
            content.hiddenStrokes += hidden
        }

        override fun undo(content: InkContent) {
            content.remove(piece.ids)
            content.hiddenStrokes -= hidden
        }
    }

    /** Ink cut and pasted in the same history. */
    data class Moved(
        val cut: Erased,
        val pasted: Pasted,
    ) : Change {
        override fun apply(content: InkContent) {
            cut.apply(content)
            pasted.apply(content)
        }

        override fun undo(content: InkContent) {
            pasted.undo(content)
            cut.undo(content)
        }
    }

    /** This side's [change] of a [cut] pasted on another side: it takes [piece] away, or puts it here. */
    class Half(
        val change: Change,
        val cut: PastedCut,
        val piece: InkPiece,
    ) : Change by change

    /**
     * [before] and [after] are the same strokes before and after a [StrokeEdit], so undo puts them back
     * exactly, with no rounding. [hidden] are the ones it made red: hidden from the Red marks while it stands.
     */
    data class Edited(
        val before: List<Stroke>,
        val after: List<Stroke>,
        val hidden: Set<StrokeId>,
    ) : Change {
        override fun apply(content: InkContent) {
            replace(content.strokes, after)
            content.hiddenStrokes += hidden
        }

        override fun undo(content: InkContent) {
            replace(content.strokes, before)
            content.hiddenStrokes -= hidden
        }

        // In place, so an edited stroke keeps its place in the drawing order.
        private fun replace(
            strokes: MutableList<Stroke>,
            with: List<Stroke>,
        ) {
            val byId = with.associateBy { it.id }
            strokes.replaceAll { byId[it.id] ?: it }
        }
    }

    /**
     * [before] and [after] are the same strokes and Pictures before and after a move across or along
     * pages, replaced in place by ID so drawing order, IDs, times and hidden strokes stay as they were.
     */
    data class Relocated(
        val before: InkPiece,
        val after: InkPiece,
    ) : Change {
        override fun apply(content: InkContent) = replace(content, after)

        override fun undo(content: InkContent) = replace(content, before)

        private fun replace(
            content: InkContent,
            with: InkPiece,
        ) {
            val strokesById = with.strokes.associateBy { it.id }
            val picturesById = with.pictures.associateBy { it.id }
            content.strokes.replaceAll { strokesById[it.id] ?: it }
            content.pictures.replaceAll { picturesById[it.id] ?: it }
        }
    }
}

/** Whether it did nothing but change or take away what [ids] name. */
internal fun Change.changesOnly(ids: InkIds): Boolean =
    when (this) {
        is Change.Edited -> {
            before.all { it.id in ids.strokes }
        }

        is Change.Erased -> {
            piece.ids.let {
                ids.strokes.containsAll(
                    it.strokes,
                ) && ids.pictures.containsAll(it.pictures)
            }
        }

        is Change.Reframed -> {
            before.id in ids.pictures
        }

        is Change.Deleted -> {
            deleted.value.id in ids.pictures
        }

        is Change.Relocated -> {
            before.ids.let { ids.strokes.containsAll(it.strokes) && ids.pictures.containsAll(it.pictures) }
        }

        else -> {
            false
        }
    }

// Puts each item back at its old place. In ascending order, each index is right once the ones
// before it are back.
private fun <T> MutableList<T>.putBack(items: List<IndexedValue<T>>) =
    items.sortedBy { it.index }.forEach { add(it.index.coerceAtMost(size), it.value) }
