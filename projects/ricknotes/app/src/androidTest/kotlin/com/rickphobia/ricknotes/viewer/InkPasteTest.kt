@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.viewer

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.test.AndroidTestCase
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.PictureSpot
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.session.PageOffset
import com.rickphobia.ricknotes.core.session.movedBy
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.DrawnStroke
import com.rickphobia.ricknotes.ink.InkCopier
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.ink.SaveThread
import com.rickphobia.ricknotes.ink.copiedInk
import com.rickphobia.ricknotes.ink.toMesh
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files

// Runs on Android so the real ink meshes, save thread and Ink files take part: page to Question and back.
class InkPasteTest : AndroidTestCase() {
    private class Clip(
        override val holdsPicture: Boolean,
        override val copiedMs: Long,
    ) : PictureClip {
        override fun read() = PictureToPaste(Uri.fromFile(File("gone.png"))).takeIf { holdsPicture }

        override suspend fun put(png: ByteArray) = Unit
    }

    private val page = PageId.ofPdfPage(0)
    private val placement = PagePlacement(page, -100f, -50f, 2f, 595f, 842f)
    private val told = mutableListOf<Int>()
    private var pastes = 0
    private lateinit var folder: File
    private lateinit var pdf: File
    private lateinit var ink: DocumentInk
    private lateinit var pad: OpenPad
    private lateinit var lasso: QuestionLasso
    private lateinit var question: QuestionPaste

    override fun setUp() {
        super.setUp()
        folder = Files.createTempDirectory(context.cacheDir.toPath(), "ink-paste").toFile()
        pdf = File(folder, "Week 1.pdf").apply { writeText("not read") }
        ink = DocumentInk.open(pdf, 1)
        pad = OpenPad(pdf.toPath(), SaveThread)
        onMain {
            copiedInk.drop()
            val number = pad.pad.newQuestion()
            val bands = QuestionBands(pad.pad, number, QuestionScrolls()).apply { resize(595, 842) }
            lasso = QuestionLasso(pad, number, InkCopier(pad.side(number), pad.finder(number)) { told += it })
            question = QuestionPaste(bands, lasso) { pastes++ }
        }
    }

    override fun tearDown() {
        onMain { copiedInk.drop() }
        ink.close()
        folder.deleteRecursively()
        super.tearDown()
    }

    fun testACutGoesToTheQuestionAsTheSameInkAndOneUndoBringsItBack() {
        val original = write("a")
        onMain {
            pageCopier().cut(setOf(original.id))
            assertEquals("faint", setOf(original.id), copiedInk.leaving)
            question.at(ScreenPoint(300f, 400f))
        }

        val pasted =
            pad.pad
                .question(1)
                .strokes
                .single()
        assertSameInk(original, pasted)
        assertEquals("selected", setOf(pasted.id), lasso.selection?.ids)
        assertEquals(1, pastes)
        onMain { ink.catchUp() }
        assertTrue("gone from the page", ink.on(page).isEmpty())
        waitFor("both files") { pasted.id !in onDisk(ink = true) && original.id !in onDisk(ink = true) }
        waitFor("the Question's file") { pasted.id in onDisk(ink = false) }

        onMain { assertTrue(ink.undo()) }
        assertEquals(listOf(original), ink.on(page).map { it.stroke })
        assertTrue(
            pad.pad
                .question(1)
                .strokes
                .isEmpty(),
        )
        waitFor("both files, after Undo") { original.id in onDisk(ink = true) && pasted.id !in onDisk(ink = false) }
    }

    fun testACopyFromTheQuestionIsPastedOnThePageSelected() {
        val original = stroke("q")
        onMain {
            pad.pad.add(1, original)
            lasso.copier.copy(setOf(original.id))
            pagePaste(Clip(holdsPicture = false, copiedMs = 0)).at(ScreenPoint(300f, 450f))
        }

        val pasted = ink.on(page).single().stroke
        assertSameInk(original, pasted)
        assertEquals(setOf(pasted.id), ink.lasso.selection?.ids)
        val box = checkNotNull(ink.lasso.selection).bounds
        assertEquals("where it was pressed", 200f, (box.left + box.right) / 2, 0.1f)
        assertEquals(250f, (box.top + box.bottom) / 2, 0.1f)
        assertEquals(listOf(original), pad.pad.question(1).strokes)
        onMain { assertTrue(ink.undo()) }
        assertTrue(ink.on(page).isEmpty())
    }

    fun testUndoRightAfterACutOnlyGivesItUp() {
        val original = write("a")
        onMain {
            pageCopier().cut(setOf(original.id))
            assertTrue(ink.undo())
        }
        assertTrue(copiedInk.leaving.isEmpty())
        assertEquals(listOf(original), ink.on(page).map { it.stroke })
        onMain { assertTrue(ink.undo()) }
        assertTrue("the next one is the stroke", ink.on(page).isEmpty())
    }

    fun testAPictureCopiedLaterIsWhatPasteIsAbout() {
        val original = write("a")
        onMain {
            pageCopier().copy(setOf(original.id))
            pagePaste(Clip(holdsPicture = true, copiedMs = Long.MAX_VALUE)).at(ScreenPoint(300f, 450f))
        }
        assertEquals("no ink pasted", listOf(original), ink.on(page).map { it.stroke })
    }

    fun testInkAndThePictureInItsLoopGoToAnotherDocumentAndOneUndoBringsBothBack() {
        val original = write("a")
        val picture = placePicture()
        val other = DocumentInk.open(File(folder, "Week 2.pdf").apply { writeText("not read") }, 1)
        onMain {
            loopRoundBoth()
            assertEquals(setOf(picture.id), ink.lasso.selection?.pictures)
            val selected = checkNotNull(ink.lasso.selection)
            pageCopier().cut(selected.ids, selected.pictures)
            assertEquals("faint", setOf(picture.id), copiedInk.leavingPictures)
            pagePaste(Clip(holdsPicture = false, copiedMs = 0), other, "Week 2.pdf").at(ScreenPoint(300f, 450f))
            ink.catchUp()
        }

        assertEquals(R.string.ink_cut_with_picture, told.single())
        val pasted = other.picturesOn(page).single()
        assertEquals(1, other.on(page).size)
        assertTrue("its image", File(other.assetsFolder, pasted.imageFile).length() > 0)
        assertNull("not selected: a drag would pull them apart", other.lasso.selection)
        assertTrue(ink.on(page).isEmpty() && ink.picturesOn(page).isEmpty())

        onMain {
            assertTrue(other.undo())
            ink.catchUp()
        }
        assertEquals(listOf(original), ink.on(page).map { it.stroke })
        assertEquals(listOf(picture), ink.picturesOn(page))
        assertTrue(other.on(page).isEmpty() && other.picturesOn(page).isEmpty())
        other.close()
    }

    fun testAPictureWhoseImageIsGoneIsNotPastedAndNothingChanges() {
        val original = write("a")
        val picture = placePicture()
        val other = DocumentInk.open(File(folder, "Week 2.pdf").apply { writeText("not read") }, 1)
        assertTrue(File(ink.assetsFolder, picture.imageFile).delete())
        onMain {
            pageCopier().cut(setOf(original.id), setOf(picture.id))
            pagePaste(Clip(holdsPicture = false, copiedMs = 0), other, "Week 2.pdf").at(ScreenPoint(300f, 450f))
        }
        assertEquals(R.string.pasted_picture_not_copied, told.last())
        assertFalse(other.canUndo)
        assertEquals(1, ink.on(page).size)
        assertEquals("still waiting", setOf(picture.id), copiedInk.leavingPictures)
        other.close()
    }

    // The stroke is at (108, 118) to (152, 124).
    private fun placePicture(): Picture {
        val image = File(folder, "image.png")
        image.outputStream().use {
            Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        lateinit var placed: Picture
        onMain { placed = ink.place(image, "png", PictureSpot(page, PictureFrame(110f, 140f, 40f, 40f))) }
        return placed
    }

    private fun loopRoundBoth() {
        val corners =
            listOf(
                100f to 110f,
                160f to 110f,
                160f to 190f,
                100f to 190f,
            ).map { PagePoint(it.first, it.second) }
        ink.lasso.down(placement, corners.first(), context.resources.displayMetrics.density)
        corners.drop(1).forEach { ink.lasso.moveTo(placement, it) }
        ink.lasso.up()
    }

    private fun pageCopier(
        on: DocumentInk = ink,
        name: String = "Week 1.pdf",
    ): InkCopier {
        val file = File(folder, name)
        return InkCopier(on.side, { InkSessions.side(file) }) { told += it }
    }

    private fun pagePaste(
        clip: PictureClip,
        on: DocumentInk = ink,
        name: String = "Week 1.pdf",
    ) = PagePaste(on, pageCopier(on, name), PicturePlacer(context, on), clip, { listOf(placement) }) { pastes++ }

    private fun stroke(id: String): Stroke {
        val points = List(9) { StrokePoint(110f + it * 5, 120f + it % 3, 0.1f + it * 0.1f, it * 10L) }
        return Stroke(StrokeId(id), page, Tool.PEN, Color.BLUE, 3f, 1_760_000_000_000, points)
    }

    private fun write(id: String) = stroke(id).also { onMain { ink.add(DrawnStroke(it, checkNotNull(it.toMesh()))) } }

    // The same but for its ID and place: moved back, only rounding is left.
    private fun assertSameInk(
        original: Stroke,
        pasted: Stroke,
    ) {
        assertFalse(pasted.id == original.id)
        val from = original.points.first()
        val to = pasted.points.first()
        val back = pasted.movedBy(PageOffset(from.x - to.x, from.y - to.y))
        original.points.zip(back.points).forEach { (was, now) ->
            assertEquals(was.x, now.x, 0.001f)
            assertEquals(was.y, now.y, 0.001f)
        }
        val points = back.points.zip(original.points) { now, was -> now.copy(x = was.x, y = was.y) }
        assertEquals(original, back.copy(id = original.id, points = points))
    }

    /** All the text of the page's Ink file, or of the Question's. */
    private fun onDisk(ink: Boolean): String {
        val file = if (ink) File(folder, "Week 1.pdf.ink.json") else File(folder, "Week 1.pdf.scratch/1.json")
        return if (file.exists()) file.readText() else ""
    }

    private operator fun String.contains(id: StrokeId) = "\"${id.value}\"" in this

    private fun waitFor(
        what: String,
        isThere: () -> Boolean,
    ) {
        val started = System.currentTimeMillis()
        while (!isThere()) {
            assertTrue(what, System.currentTimeMillis() - started < 5_000)
            Thread.sleep(50)
        }
    }

    private fun onMain(block: suspend () -> Unit) = runBlocking(Dispatchers.Main) { block() }
}
