@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.test.AndroidTestCase
import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.PictureSpot
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.DrawnStroke
import com.rickphobia.ricknotes.ink.InkCopier
import com.rickphobia.ricknotes.ink.toMesh
import com.rickphobia.ricknotes.snip.toPng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.nio.file.Files

// Runs on Android so the real ink, Picture decoder, file provider and content resolver take part.
// The clipboard is a stand-in, except in the one test that goes through Android's.
class CopyPasteTest : AndroidTestCase() {
    private class StandInClip(
        var uri: Uri?,
        var broken: Boolean = false,
    ) : PictureClip {
        var copied: ByteArray? = null
        override val holdsPicture get() = uri != null
        override val copiedMs = 0L

        override fun read() = uri?.let { PictureToPaste(it) }

        override suspend fun put(png: ByteArray) {
            if (broken) throw IOException("no room")
            copied = png
        }
    }

    private val clip = StandInClip(null)
    private val shown = mutableListOf<PageId>()
    private var lassoPicked = false
    private lateinit var folder: File
    private lateinit var pdf: File
    private lateinit var ink: DocumentInk
    private var page = PageId("set up before each test")

    // The page as it is on screen: 2 pixels to the point, its corner at (-100, -50).
    private val placements get() = listOf(PagePlacement(page, -100f, -50f, 2f, 595f, 842f))

    override fun setUp() {
        super.setUp()
        folder = Files.createTempDirectory(context.cacheDir.toPath(), "copy-paste").toFile()
        // Never read: everything here is on an Inserted page.
        pdf = File(folder, "Week 1.pdf").apply { writeText("not read") }
        ink = DocumentInk.open(pdf, 1)
        page = checkNotNull(ink.insertPageAfter(PageId.ofPdfPage(0), PageBackground.BLANK)).id
    }

    override fun tearDown() {
        ink.close()
        folder.deleteRecursively()
        super.tearDown()
    }

    fun testCopyAsPictureIsThePngOfTheLoopWithInkAndPictures() {
        placeGreen(PictureFrame(150f, 150f, 20f, 20f))
        addRedStroke()
        loop(100f, 100f, 200f, 180f)

        onMain { copier().toClipboard() }

        val png = checkNotNull(BitmapFactory.decodeByteArray(checkNotNull(clip.copied), 0, clip.copied!!.size))
        assertEquals("4 pixels to the point", 400f, png.width.toFloat(), 4f)
        assertEquals(320f, png.height.toFloat(), 4f)
        assertEquals("ink", Color.RED, png.at(120f, 120f))
        assertEquals("Picture", Color.GREEN, png.at(160f, 160f))
        assertEquals("paper", Color.WHITE, png.at(190f, 110f))
        assertEquals("nothing on the page changed", 1, ink.picturesOn(page).size)
    }

    fun testCopyToNewPageIsOnePageWithOnePictureAndOneUndo() {
        addRedStroke()
        loop(100f, 100f, 200f, 180f)
        val before = ink.pages

        onMain { copier().toNewPage() }

        val added = ink.pages[2]
        assertEquals(before + added, ink.pages)
        assertEquals(PageBackground.BLANK, added.background)
        val picture = ink.picturesOn(added.id).single()
        assertEquals("the size it was", 100f, picture.widthPt, 1f)
        assertEquals("scrolled to", listOf(added.id), shown)
        assertEquals("selected", picture.id, ink.lasso.selection?.picture)
        onMain { ink.undo() }
        assertEquals(before, ink.pages)
        assertTrue(ink.picturesOn(added.id).isEmpty())
        onMain { ink.redo() }
        assertEquals(listOf(picture), ink.picturesOn(added.id))
    }

    fun testAFailedCopyChangesNothing() {
        clip.broken = true
        addRedStroke()
        loop(100f, 100f, 200f, 180f)
        val before = ink.snapshot()

        onMain { copier().toClipboard() }
        // A file where the images' folder goes makes the copy fail, as a full disk would.
        ink.assetsFolder.writeText("not a folder")
        onMain { copier().toNewPage() }

        assertNull(clip.copied)
        assertSameInk(before.pages to before.strokes to before.pictures)
        assertNotNull("still selected, to try again", ink.lasso.selection)
    }

    fun testPastePlacesOnePictureAtThePressedSpotSelected() {
        clip.uri = Uri.fromFile(greenPng())

        onMain { paster().at(ScreenPoint(300f, 450f)) }

        val picture = ink.picturesOn(page).single()
        assertEquals(200f, picture.left + picture.widthPt / 2, 0.5f)
        assertEquals(250f, picture.top + picture.heightPt / 2, 0.5f)
        assertEquals(picture.id, ink.lasso.selection?.picture)
        assertTrue(lassoPicked)
        onMain { ink.undo() }
        assertTrue("one undo step", ink.picturesOn(page).isEmpty())
    }

    fun testAClipThatIsNoPictureOrCantBeReadChangesNothing() {
        val before = ink.snapshot()
        val words = File(folder, "words.png").apply { writeText("only words") }

        for (uri in listOf(null, Uri.fromFile(words), Uri.fromFile(File(folder, "gone.png")))) {
            clip.uri = uri
            onMain { paster().at(ScreenPoint(300f, 450f)) }
        }

        assertSameInk(before.pages to before.strokes to before.pictures)
        assertFalse(lassoPicked)
    }

    fun testAPastedPictureIsSavedStraightAway() {
        clip.uri = Uri.fromFile(greenPng())
        onMain { paster().at(ScreenPoint(300f, 450f)) }

        val name = ink.picturesOn(page).single().imageFile
        val inkFile = File(folder, "Week 1.pdf.ink.json")
        val started = System.currentTimeMillis()
        while (!(inkFile.exists() && name in inkFile.readText())) {
            assertTrue("saved within a second", System.currentTimeMillis() - started < 1_000)
            Thread.sleep(20)
        }
    }

    fun testAPictureCopiedByTheAppIsReadableThroughItsLink() {
        val copied = File(context.cacheDir, "copied")
        onMain { AndroidPictureClip(context).put(greenPng().readBytes()) }
        onMain { AndroidPictureClip(context).put(greenPng().readBytes()) }

        assertEquals("only the newest is kept", 1, copied.list()?.size)
    }

    private fun placer() = PicturePlacer(context, ink)

    private fun copier() = LassoCopy(PdfPages(pdf), listOf(PageSize(595, 842)), ink, placer(), clip) { shown.add(it) }

    private fun paster() = PagePaste(ink, noInk(), placer(), clip, { placements }) { lassoPicked = true }

    private fun noInk() = InkCopier(ink.side, { null }) {}

    // The app does all of this on the main thread, where a Toast can show too.
    private fun onMain(block: suspend () -> Unit) = runBlocking(Dispatchers.Main) { block() }

    private fun assertSameInk(before: Any) {
        val now = ink.snapshot()
        assertEquals(before, now.pages to now.strokes to now.pictures)
    }

    private fun loop(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ) = onMain {
        val at = placements.single()
        val density = context.resources.displayMetrics.density
        ink.lasso.down(at, PagePoint(left, top), density)
        listOf(PagePoint(right, top), PagePoint(right, bottom), PagePoint(left, bottom)).forEach {
            ink.lasso.moveTo(at, it)
        }
        ink.lasso.up()
    }

    private fun addRedStroke() =
        onMain {
            val points = List(9) { StrokePoint(110f + it * 5, 120f, 1f, it * 10L) }
            val stroke = Stroke(StrokeId("red"), page, Tool.PEN, Color.RED, 6f, 1_760_000_000_000, points)
            ink.add(DrawnStroke(stroke, checkNotNull(stroke.toMesh())))
        }

    private fun placeGreen(frame: PictureFrame) = onMain { ink.place(greenPng(), "png", PictureSpot(page, frame)) }

    private fun greenPng(): File {
        val green = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        return File(folder, "green.png").apply { writeBytes(green.toPng()) }
    }

    // The colour at a page point, in a picture of the loop from (100, 100).
    private fun Bitmap.at(
        x: Float,
        y: Float,
    ) = getPixel(((x - 100f) * 4).toInt(), ((y - 100f) * 4).toInt())
}
