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
import com.rickphobia.ricknotes.core.inkfile.InkFileCodec
import com.rickphobia.ricknotes.core.inkfile.InkFileDamaged
import com.rickphobia.ricknotes.core.inkfile.InkPage
import java.io.IOException
import java.nio.file.Path
import java.util.UUID

/** Something the student should be told about when a Document opens. */
sealed interface SessionWarning {
    /** The PDF has [nowPages] pages but had [recordedPages] when its ink was last saved: ink may not line up. */
    data class PdfPageCountChanged(
        val recordedPages: Int,
        val nowPages: Int,
    ) : SessionWarning

    /** The Ink file can't be read, so the Document is open read-only and the file is left alone. */
    data class InkFileUnreadable(
        val error: InkFileDamaged,
    ) : SessionWarning
}

/**
 * One open Document's ink: the seam the screen talks to (spec, Seam 1). It loads the Ink file
 * beside the PDF, keeps the strokes and Pictures, and saves them through an [AutoSave]: [SAVE_DELAY_MS] after
 * the last change or at once on [saveNow], with a Version of the Ink file on open and, while ink is
 * being added, before the first save at least [VERSION_INTERVAL_MS] after the last one. It may be
 * called from any thread. A save that finds the Ink file changed on disk since it was read keeps
 * that file as a Conflict copy, offered with Keep mine and Keep the other on the next open; this
 * session stays writable, so the pen is never stopped mid-page.
 *
 * It is the one seam for every change to a Document's ink, so its operations stay together even
 * past detekt's function count.
 */
@Suppress("TooManyFunctions")
class DocumentSession private constructor(
    private val store: InkFileStore,
    clock: Clock,
    listener: SaveListener,
    opened: Opened,
    pdfPageCount: Int,
    val warnings: List<SessionWarning>,
) : SavingSession {
    private val unreadable = warnings.any { it is SessionWarning.InkFileUnreadable }
    private val pageCount = pdfPageCount
    private val assets = PictureAssets(store.pdf)
    private val conflicts = InkConflicts(store, clock)

    // Guarded by [lock], like [pendingConflicts]. Replaced only by Keep the other.
    private var content = opened.ink
    private var history = opened.ink.history(pageCount)

    // The Conflict copies found on open, each dropped once resolved. An unreadable Ink file isn't
    // offered them: it is never written.
    private var pendingConflicts: List<Path> = if (unreadable) emptyList() else conflicts.pending()

    private val saving =
        AutoSave(
            store.inkFile,
            opened.seen,
            clock,
            listener,
            snapshot = { history.saved(content, pageCount) },
        ) { InkFileCodec.encode(it).toByteArray(Charsets.UTF_8) }
    private val lock = saving.lock

    /** Pending Conflict copy to resolve with [keepMine] or [keepTheOther] before writing, if any. */
    val conflictCopy: String? get() = synchronized(lock) { pendingConflicts.firstOrNull()?.fileName?.toString() }

    /** Nothing may be drawn while the Ink file is unreadable or a Conflict copy is pending. */
    val readOnly: Boolean get() = unreadable || conflictCopy != null

    /** The background printed into this Document's pages if the app made it as a Notebook, else null. */
    val notebook: PageBackground? get() = synchronized(lock) { content.notebook }

    /** The red strokes hidden as not a mistake, which no Red mark offers again. */
    val hiddenStrokes: Set<StrokeId> get() = synchronized(lock) { content.hiddenStrokes }

    /**
     * Hides these stroke IDs as not a mistake, for good. It saves like any change but isn't an undo
     * step: it is a Red ink list action, not an edit of the page.
     */
    fun hideNotMistakes(ids: Set<StrokeId>) {
        checkWritable()
        synchronized(lock) {
            if (content.hiddenStrokes.containsAll(ids)) return
            content = content.copy(hiddenStrokes = content.hiddenStrokes + ids)
            saving.changed()
        }
    }

    /** Every page in the order it shows: the PDF's own pages with any Inserted pages between them. */
    val pages: List<InkPage> get() = synchronized(lock) { history.pages }

    val strokes: List<Stroke> get() = synchronized(lock) { history.strokes }

    /** The Pictures on every page, in drawing order: a later one is drawn over an earlier one. */
    val pictures: List<Picture> get() = synchronized(lock) { history.pictures }

    /** The folder that holds the Pictures' images: a Picture's image is `assetsFolder/imageFile`. */
    val assetsFolder: Path get() = assets.folder

    override val status: SaveStatus get() = saving.status

    val canUndo: Boolean get() = synchronized(lock) { history.canUndo }

    val canRedo: Boolean get() = synchronized(lock) { history.canRedo }

    fun addStroke(stroke: Stroke) {
        checkWritable()
        edit { history.add(stroke) }
    }

    /** Removes the strokes with these IDs, as one undo step; IDs of strokes that aren't here are ignored. */
    fun eraseStrokes(ids: Set<StrokeId>) {
        checkWritable()
        edit { history.erase(ids) }
    }

    /** One Lasso drag, ignoring absent IDs. Returns false without an undo step if nothing moved. */
    fun moveStrokes(
        ids: Set<StrokeId>,
        offset: PageOffset,
    ): Boolean {
        checkWritable()
        return edit { history.move(ids, offset) }
    }

    /**
     * Copies [image] into the Document's `.assets` folder under a new name ending in [extension]
     * (such as "png"), then places it on page [pageId] at [frame], as one undo step. The copy is
     * there before the Ink file can refer to it, and [image] itself is never changed.
     *
     * @throws PictureNotPlaced if the image can't be copied; nothing is placed then.
     */
    fun placePicture(
        image: Path,
        extension: String,
        pageId: PageId,
        frame: PictureFrame,
    ): Picture {
        checkWritable()
        require(pages.any { it.id == pageId }) { "page ${pageId.value} is not in ${store.fileName}" }
        val id = UUID.randomUUID().toString()
        val name = "$id.$extension"
        // Copied outside the lock: a large image must not hold up the pen.
        assets.copyIn(image, name)
        val picture = Picture(PictureId(id), pageId, name, frame.left, frame.top, frame.widthPt, frame.heightPt)
        edit { history.place(picture) }
        return picture
    }

    /** Moves or resizes [id] as one step. The caller keeps its page and shape (see `resizedPicture`).
     * Returns false without an undo step if the Picture is absent or already at [frame].
     */
    fun reframePicture(
        id: PictureId,
        frame: PictureFrame,
    ): Boolean {
        checkWritable()
        return edit { history.reframe(id, frame) }
    }

    /** Removes [id] if present, keeping its image in `.assets` for undo and Versions. */
    fun deletePicture(id: PictureId): Boolean {
        checkWritable()
        return edit { history.delete(id) }
    }

    /** The Notebook runs in page order, including the implicit first Chapter. Empty for a lecture PDF. */
    val chapters: List<Chapter> get() = synchronized(lock) { history.chapters.toList() }

    /** Names the Chapter starting at [firstPage]. Unchanged names do not add an undo step. */
    fun renameChapter(
        firstPage: PageId,
        name: String,
    ): Boolean {
        checkWritable()
        return edit { history.renameChapter(firstPage, name.trim()) }
    }

    private fun notebookPaper() = checkNotNull(notebook) { "${store.pdf.fileName} is not a Notebook" }

    /** Extends the Chapter beginning at [firstPage], even if another Chapter follows it. */
    fun addNotebookPage(firstPage: PageId): InkPage = insert(notebookPaper()) { history.appendTo(firstPage, it) }

    /** Appends a Chapter and its first page to the Notebook in one undo step. */
    fun addChapter(): InkPage = insert(notebookPaper()) { history.addChapter(it) }

    /** Inserts a page after [after] in one undo step. Only the Ink file changes. */
    fun insertPageAfter(
        after: PageId,
        background: PageBackground,
    ): InkPage = insert(background) { history.insertPage(it, after) }

    // The history records both page and boundary changes under the same lock.
    private fun insert(
        background: PageBackground,
        change: (InkPage) -> Boolean,
    ): InkPage {
        checkWritable()
        val page = InkPage(PageId("$INSERTED_PAGE_PREFIX${UUID.randomUUID()}"), background)
        edit { change(page) }
        return page
    }

    /**
     * Removes the Inserted page [id] with its strokes and Pictures, as one undo step, so undo brings
     * them all back. Returns false if absent or the only page of a Chapter.
     * Pictures' images stay in `.assets`. Removing a first page promotes the next one.
     *
     * @throws IllegalArgumentException for one of the PDF's own pages, which can't be removed.
     */
    fun removePage(id: PageId): Boolean {
        checkWritable()
        return edit { history.removePage(id) }
    }

    /** The pages, strokes and Pictures as they are now, read together, for an Export. */
    fun snapshot(): DocumentSnapshot =
        synchronized(lock) {
            DocumentSnapshot(
                pageCount,
                history.pages,
                history.strokes,
                history.pictures,
                inkUnreadable = unreadable,
                conflictWaiting = pendingConflicts.isNotEmpty(),
            )
        }

    /** True if page [id] has any strokes or Pictures on it: removing it then asks first. */
    fun hasInk(id: PageId): Boolean = synchronized(lock) { history.hasInk(id) }

    /**
     * Keep mine: moves the [conflictCopy] into Versions and keeps the ink as it is.
     *
     * @throws ConflictNotResolved if it can't be moved; nothing changes then.
     */
    fun keepMine(): Unit =
        synchronized(lock) {
            conflicts.keepMine(nextConflict())
            pendingConflicts = pendingConflicts.drop(1)
        }

    /**
     * Keep the other: puts the [conflictCopy] in place of the Ink file, after moving the Ink file into
     * Versions, and shows the copy's ink.
     *
     * @throws ConflictNotResolved if the copy can't be read or moved; the ink stays as it was then.
     */
    fun keepTheOther(): Unit =
        saving.replaceFile {
            synchronized(lock) {
                val kept = conflicts.keepTheOther(nextConflict())
                content = kept.ink
                history = content.history(pageCount)
                pendingConflicts = pendingConflicts.drop(1)
                kept.seen
            }
        }

    private fun nextConflict(): Path =
        checkNotNull(pendingConflicts.firstOrNull()) {
            "${store.fileName} has no Conflict copy"
        }

    private fun checkWritable() = check(!readOnly) { "${store.fileName} is open read-only" }

    /** Takes back the last change, or returns false if there is none. Saved like any change. */
    fun undo(): Boolean = edit { history.undo() }

    /** Makes the last undone change again, or returns false if there is none. Saved like any change. */
    fun redo(): Boolean = edit { history.redo() }

    // Makes a change to the strokes and, if [change] says it changed anything, schedules a save.
    private fun edit(change: () -> Boolean): Boolean =
        synchronized(lock) {
            change().also { changed -> if (changed) saving.changed() }
        }

    /** Saves any changes now, for when the app goes to the background or the Document closes. */
    override fun saveNow() = saving.saveNow()

    // Unreadable ink has no seen file and is never overwritten.
    private class Opened(
        val ink: InkFile,
        val seen: SeenFile?,
    )

    companion object {
        const val SAVE_DELAY_MS = AutoSave.SAVE_DELAY_MS
        const val RETRY_DELAY_MS = AutoSave.RETRY_DELAY_MS
        const val VERSION_INTERVAL_MS = AutoSave.VERSION_INTERVAL_MS

        /** Resolve an Entry before opening its Tab, without starting a session or taking a Version. */
        fun savedPageIndex(
            pdf: Path,
            page: PageId,
        ): Int? {
            val ink = load(InkFileStore(pdf)).second ?: return null
            return ink.pages.indexOfFirst { it.id == page }.takeIf { it >= 0 }
        }

        // An Inserted page's ID is this and a random UUID, so it never clashes with `pdf-<number>`.
        private const val INSERTED_PAGE_PREFIX = "inserted-"

        /**
         * Opens the ink of the Document at [pdf], which has [pdfPageCount] pages. A missing Ink file
         * starts empty; an unreadable one opens read-only with a warning.
         */
        fun open(
            pdf: Path,
            pdfPageCount: Int,
            clock: Clock,
            listener: SaveListener = object : SaveListener {},
        ): DocumentSession = open(InkFileStore(pdf), pdfPageCount, clock, listener)

        internal fun open(
            store: InkFileStore,
            pdfPageCount: Int,
            clock: Clock,
            listener: SaveListener,
        ): DocumentSession {
            val (contents, loaded) =
                try {
                    load(store)
                } catch (e: InkFileDamaged) {
                    // No Version of a damaged file: it would push a good Version out of the newest 10.
                    return readOnly(store, clock, listener, pdfPageCount, e)
                }
            val warnings =
                listOfNotNull(
                    loaded?.takeIf { it.pdfPageCount != pdfPageCount }?.let {
                        SessionWarning.PdfPageCountChanged(it.pdfPageCount, pdfPageCount)
                    },
                )
            val start = Opened(loaded ?: InkFile.empty(pdfPageCount), contents.seen)
            return try {
                DocumentSession(store, clock, listener, start, pdfPageCount, warnings).also {
                    if (loaded != null) it.saving.takeVersion()
                }
            } catch (e: InkFileDamaged) {
                // The folder couldn't be listed for Conflict copies (InkConflicts.pending).
                readOnly(store, clock, listener, pdfPageCount, e)
            }
        }

        /** The Ink file as read, and its ink, or null if there is none. */
        private fun load(store: InkFileStore): Pair<FileContents, InkFile?> {
            val contents =
                try {
                    store.read()
                } catch (e: IOException) {
                    throw InkFileDamaged(store.fileName, "can't read it", e)
                }
            return contents to contents.bytes?.let { InkFileCodec.decode(String(it, Charsets.UTF_8), store.fileName) }
        }

        private fun readOnly(
            store: InkFileStore,
            clock: Clock,
            listener: SaveListener,
            pdfPageCount: Int,
            error: InkFileDamaged,
        ) = DocumentSession(
            store,
            clock,
            listener,
            // No file seen: it is never written.
            Opened(InkFile.empty(pdfPageCount), null),
            pdfPageCount,
            listOf(SessionWarning.InkFileUnreadable(error)),
        )
    }
}
