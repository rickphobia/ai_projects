package com.rickphobia.ricknotes.ink

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.PictureSpot
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.inkfile.Chapter
import com.rickphobia.ricknotes.core.inkfile.InkPage
import com.rickphobia.ricknotes.core.session.DocumentSnapshot
import com.rickphobia.ricknotes.core.session.InkSide
import com.rickphobia.ricknotes.core.session.SaveStatus
import com.rickphobia.ricknotes.core.session.SessionWarning
import com.rickphobia.ricknotes.core.session.StrokeEdit
import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The ink of one open Document: its strokes and Pictures for drawing, kept in `core`'s Document
 * session, which saves them to the Ink file beside [pdf] and keeps their undo history. [saveStatus]
 * follows the session, so the screen can show "Not saved".
 *
 * It is the screen's one way to change a Document's ink, so its operations stay together past detekt's function count.
 */
@Suppress("TooManyFunctions")
internal class DocumentInk private constructor(
    private val pdf: File,
    private val held: HeldSession,
    loaded: List<DrawnStroke>,
) : StrokeList {
    private val session = held.session
    val side: InkSide = held.side
    private val strokes = mutableStateListOf<DrawnStroke>().apply { addAll(loaded) }
    private val pictures = mutableStateListOf<Picture>().apply { addAll(session.pictures) }
    private val pageList = mutableStateOf(session.pages)
    private val chapterList = mutableStateOf(session.chapters)

    /** Every page in the order it shows, Inserted pages included. */
    val pages: List<InkPage> get() = pageList.value
    val chapters: List<Chapter> get() = chapterList.value

    // Counts changes, so Compose reads canUndo and canRedo again after each one.
    private val changes = mutableIntStateOf(0)

    // The session's revision these strokes and Pictures match.
    private var drawnRevision = held.revision.intValue

    /** The session's revision: it moves on whenever any Tab of the Document changes its ink. */
    val revision: Int get() = held.revision.intValue

    /** True while nothing may be drawn: an unreadable Ink file, or a [conflictCopy] not yet resolved. */
    val readOnly: Boolean get() = changes.intValue.let { session.readOnly }

    /** The sync app's Conflict copy of the Ink file to choose about before writing, or null. */
    val conflictCopy: String? get() = changes.intValue.let { session.conflictCopy }

    /** True while Keep mine or Keep the other, tapped in any Tab, is moving the files. */
    val resolving: Boolean get() = held.resolving.value

    /** The background printed into this Document if the app made it as a Notebook, else null. */
    val notebook: PageBackground? get() = changes.intValue.let { session.notebook }

    /** The red strokes hidden as not a mistake; read again after each change, like [readOnly]. */
    val hiddenStrokes: Set<StrokeId> get() = changes.intValue.let { session.hiddenStrokes }

    val assetsFolder: File get() = session.assetsFolder.toFile()
    val warnings: List<SessionWarning> get() = changes.intValue.let { session.warnings }
    val saveStatus: SaveStatus get() = held.status.current.value
    val canUndo: Boolean get() = changes.intValue.let { session.canUndo || copiedInk.canGiveUp(side) }
    val canRedo: Boolean get() = changes.intValue.let { session.canRedo }

    val eraser: EraserTool by lazy { EraserTool(this) }
    val lasso: LassoTool by lazy { LassoTool(this) }

    /** The Document's pages, strokes and Pictures as saved in the session now, for an Export. */
    fun snapshot(): DocumentSnapshot = session.snapshot()

    override fun add(stroke: DrawnStroke) {
        session.addStroke(stroke.stroke)
        strokes.add(stroke)
        changed()
    }

    override fun dry(stroke: DrawnStroke): Boolean = strokes.replaceWet(stroke)

    /**
     * Hides these red strokes as not a mistake, for good; not an undo step. Every Tab of the
     * Document counts its Red marks again.
     */
    fun hideNotMistakes(ids: Set<StrokeId>) {
        session.hideNotMistakes(ids)
        AppLog.i("Not a mistake: ${ids.size} strokes hidden")
        held.revision.intValue++
        drawnRevision = held.revision.intValue
        changes.intValue++
    }

    /** Removes the strokes with these IDs, as one undo step. */
    fun delete(ids: Set<StrokeId>) {
        session.eraseStrokes(ids)
        strokes.removeAll { it.stroke.id in ids }
        changed()
    }

    /** Moves, recolours or resizes the strokes with these IDs, as one undo step; false if nothing changed. */
    fun edit(
        ids: Set<StrokeId>,
        edit: StrokeEdit,
    ): Boolean = session.editStrokes(ids, edit).also { changed -> if (changed) followSession() }

    /** Moves or resizes the Picture [id] to [frame], as one undo step; false if nothing changed. */
    fun reframe(
        id: PictureId,
        frame: PictureFrame,
    ): Boolean = session.reframePicture(id, frame).also { changed -> if (changed) followSession() }

    /** Takes the Picture [id] off its page, as one undo step. Its image stays in `.assets`. */
    fun deletePicture(id: PictureId) {
        if (session.deletePicture(id)) followSession() else AppLog.w("delete of Picture ${id.value}, which isn't here")
    }

    /**
     * Copies [image] off the main thread and places it at [spot], as one undo step.
     * @throws com.rickphobia.ricknotes.core.session.PictureNotPlaced if the image can't be copied.
     */
    suspend fun place(
        image: File,
        extension: String,
        spot: PictureSpot,
    ): Picture {
        val copy = { session.placePicture(image.toPath(), extension, spot.pageId, spot.frame, spot.newPage) }
        return InkSessions.keepOpen(pdf) { withContext(Dispatchers.IO) { copy() }.also { followSession() } }
    }

    /** Adds an Inserted page with [background] after page [after], as one undo step; null if [after] is gone. */
    fun insertPageAfter(
        after: PageId,
        background: PageBackground,
    ): InkPage? = inserted(session.insertPageAfter(after, background), after)

    /** Adds a page at the end of the Chapter whose pages show as [shown]; null if they are all gone. */
    fun addNotebookPage(shown: List<PageId>): InkPage? = inserted(session.addNotebookPage(shown), shown.last())

    // A page another Tab removed can still be on screen for a moment, so its button may be tapped.
    private fun inserted(
        page: InkPage?,
        after: PageId,
    ): InkPage? {
        if (page == null) {
            AppLog.w("no page added to ${pdf.name}: ${after.value} is gone")
        } else {
            AppLog.i("added page ${page.id.value} after ${after.value} in ${pdf.name}")
            followSession()
        }
        return page
    }

    fun addChapter() {
        session.addChapter()
        AppLog.i("added Chapter ${session.chapters.size} to ${pdf.name}")
        followSession()
    }

    fun renameChapter(
        firstPage: PageId,
        name: String,
    ) {
        if (session.renameChapter(firstPage, name)) followSession()
    }

    /** True if page [id] has strokes or Pictures, so removing it asks first. */
    fun hasInk(id: PageId): Boolean = session.hasInk(id)

    /** Removes the Inserted page [id] with its ink, as one undo step; undo brings them back. */
    fun removePage(id: PageId) {
        lasso.clear()
        if (session.removePage(id)) {
            AppLog.i("removed page ${id.value} from ${pdf.name}")
            followSession()
        } else {
            AppLog.w("cannot remove page ${id.value}: missing or the only page of its Chapter")
        }
    }

    // A selection may hold strokes that an undo or redo takes away, so it is let go of.

    /** False, changing nothing, for a pasted Cut whose other side is closed or gone. */
    fun undo(): Boolean {
        lasso.clear()
        if (copiedInk.giveUp(side)) return true
        return session.undo().also { undone -> if (undone) followSession() else AppLog.w("nothing undone") }
    }

    fun redo() {
        lasso.clear()
        if (session.redo()) followSession() else AppLog.w("redo with nothing to redo")
    }

    /**
     * Keeps this tablet's ink and moves the Conflict copy into Versions, off the main thread. Does
     * nothing while another choice is [resolving].
     *
     * @throws com.rickphobia.ricknotes.core.session.ConflictNotResolved if it can't be moved.
     */
    suspend fun keepMine() = held.resolveConflict(pdf, KEPT_MINE, session::keepMine, ::followSession)

    /**
     * Puts the Conflict copy in place of the Ink file and moves the Ink file into Versions, off the
     * main thread. Does nothing while another choice is [resolving].
     *
     * @throws com.rickphobia.ricknotes.core.session.ConflictNotResolved if it can't be read or moved.
     */
    suspend fun keepTheOther() = held.resolveConflict(pdf, KEPT_OTHER, session::keepTheOther, ::followSession)

    /** The page's Pictures, drawn under its strokes in this order. */
    fun picturesOn(pageId: PageId): List<Picture> = pictures.filter { it.pageId == pageId }

    /** The page's strokes in drawing order: highlighter first, so it sits under the pen's writing. */
    fun on(pageId: PageId): List<DrawnStroke> =
        strokes
            .filter { it.stroke.pageId == pageId && !eraser.hides(it.stroke.id) }
            .sortedBy { it.stroke.tool != Tool.HIGHLIGHTER }

    // After this Tab's own undo, redo, Lasso edit, placing or delete: draws the session's ink, which now
    // holds every Tab's changes.
    private fun followSession() {
        redraw()
        held.revision.intValue++
        drawnRevision = held.revision.intValue
    }

    /**
     * Draws what another Tab of the Document changed. Its selection may hold strokes that changed,
     * so it is let go of.
     */
    fun catchUp() {
        if (drawnRevision == held.revision.intValue) return
        lasso.clear()
        redraw()
        drawnRevision = held.revision.intValue
    }

    // After this Tab added or erased strokes itself. If another Tab's change isn't drawn yet, this
    // Tab stays behind, so catchUp still draws it.
    private fun changed() {
        val current = drawnRevision == held.revision.intValue
        held.revision.intValue++
        if (current) drawnRevision = held.revision.intValue
        changes.intValue++
    }

    // Keep meshes for strokes that haven't changed when following the session.
    private fun redraw() {
        val built = strokes.associateBy { it.stroke.id }
        val now =
            session.strokes.mapNotNull { stroke ->
                built[stroke.id]?.takeIf { it.stroke == stroke }
                    ?: stroke.toMesh()?.let { DrawnStroke(stroke, it) }
            }
        strokes.clear()
        strokes.addAll(now)
        pictures.clear()
        pictures.addAll(session.pictures)
        // Structural equality avoids laying out the pages again after a stroke edit.
        pageList.value = session.pages
        chapterList.value = session.chapters
        changes.intValue++
    }

    /** Saves on the save thread without waiting: for when the app goes to the background. */
    fun saveInBackground() = SaveThread.run(session::saveNow)

    /** Saves what is left; the session keeps retrying after this if that save fails. */
    fun close() = InkSessions.close(pdf)

    companion object {
        /** Opens the ink beside [pdf] and builds every stroke's mesh. Slow: call it off the main thread. */
        fun open(
            pdf: File,
            pageCount: Int,
        ): DocumentInk {
            val held = InkSessions.open(pdf, pageCount)
            val strokes = held.session.strokes
            AppLog.i("loaded ${strokes.size} strokes for ${pdf.name}")
            val drawn = strokes.mapNotNull { stroke -> stroke.toMesh()?.let { DrawnStroke(stroke, it) } }
            return DocumentInk(pdf, held, drawn)
        }
    }
}
