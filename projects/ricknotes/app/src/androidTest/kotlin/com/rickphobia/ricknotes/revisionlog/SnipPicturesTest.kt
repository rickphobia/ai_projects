@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.revisionlog

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.test.AndroidTestCase
import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.PictureSpot
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.redink.RedMark
import com.rickphobia.ricknotes.core.revisionlog.EntryKind
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.files.PdfEntry
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.DrawnStroke
import com.rickphobia.ricknotes.ink.toMesh
import com.rickphobia.ricknotes.snip.toPng
import com.rickphobia.ricknotes.viewer.PageSize
import com.rickphobia.ricknotes.viewer.PdfPages
import com.rickphobia.ricknotes.viewer.documentPages
import com.rickphobia.ricknotes.viewer.overPage
import com.rickphobia.ricknotes.viewer.renderRedMarkPicture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files

// Runs on Android so the real page, ink and Picture drawing take part, down to the saved PNGs.
class SnipPicturesTest : AndroidTestCase() {
    private val pdfPage = PageId.ofPdfPage(0)
    private lateinit var folder: File
    private lateinit var ink: DocumentInk
    private lateinit var pages: PdfPages
    private lateinit var pageSizes: List<PageSize>
    private lateinit var adder: RevisionLogAdder

    override fun setUp() {
        super.setUp()
        folder = Files.createTempDirectory(context.cacheDir.toPath(), "snip-pictures").toFile()
        val pdf = File(folder, "Week 1.pdf").apply { writePdf(this) }
        ink = DocumentInk.open(pdf, 1)
        pages = PdfPages(pdf)
        pageSizes = runBlocking { pages.open() }
        val document = PdfEntry(pdf.path, "", pdf.name)
        val scope = CoroutineScope(Dispatchers.Main)
        adder = RevisionLogAdder(document, CourseFolder(folder), pages, pageSizes, ink, scope)
    }

    override fun tearDown() {
        adder.release()
        pages.close()
        ink.close()
        folder.deleteRecursively()
        super.tearDown()
    }

    fun testAPictureIsOnBothSidesUnderTheInk() {
        place(Color.GREEN, PictureFrame(110f, 110f, 40f, 40f), pdfPage)
        addRedStroke(pdfPage)

        val (front, back) = addLoop(pdfPage)

        assertEquals("the ink isn't on the front", Color.GREEN, front.at(130f, 120f))
        assertEquals("the ink is over the Picture on the back", Color.RED, back.at(130f, 120f))
        for (side in listOf(front, back)) {
            assertEquals("Picture", Color.GREEN, side.at(130f, 140f))
            assertEquals("page", PAPER, side.at(190f, 170f))
        }
    }

    fun testPicturesOverlapInThePagesOrder() {
        place(Color.GREEN, PictureFrame(110f, 130f, 40f, 40f), pdfPage)
        place(Color.BLUE, PictureFrame(130f, 130f, 40f, 40f), pdfPage)
        addRedStroke(pdfPage)

        for (side in addLoop(pdfPage)) {
            assertEquals("only the first", Color.GREEN, side.at(120f, 150f))
            assertEquals("the later one is on top", Color.BLUE, side.at(140f, 150f))
        }
    }

    fun testAPicturePartlyInsideIsCutAtTheEdge() {
        place(Color.GREEN, PictureFrame(180f, 160f, 80f, 80f), pdfPage)
        addRedStroke(pdfPage)

        for (side in addLoop(pdfPage)) {
            assertEquals("the loop's width", 400f, side.width.toFloat(), 4f)
            assertEquals("the loop's height", 320f, side.height.toFloat(), 4f)
            assertEquals("Picture, in the corner", Color.GREEN, side.at(198f, 178f))
            assertEquals("page beside it", PAPER, side.at(178f, 170f))
            assertEquals("page above it", PAPER, side.at(190f, 158f))
        }
    }

    fun testAPictureOnAnInsertedPage() {
        val page = runBlocking(Dispatchers.Main) { checkNotNull(ink.insertPageAfter(pdfPage, PageBackground.BLANK)).id }
        place(Color.GREEN, PictureFrame(110f, 130f, 40f, 40f), page)
        place(Color.BLUE, PictureFrame(150f, 130f, 40f, 40f), pdfPage)
        addRedStroke(page)

        for (side in addLoop(page)) {
            assertEquals("Picture", Color.GREEN, side.at(130f, 150f))
            assertEquals("another page's Picture stays there", Color.WHITE, side.at(170f, 150f))
        }
    }

    fun testARedMarksWholePageShowsThePicture() {
        place(Color.GREEN, PictureFrame(100f, 100f, 60f, 60f), pdfPage)
        addRedStroke(pdfPage)
        val mark = RedMark(pdfPage, listOf(StrokeId("red")), PageRect(110f, 117f, 150f, 123f))

        val (front, back) = added { check(adder.addRedMark(mark) {}) }

        val scale = front.width / 595f
        assertEquals("ink not on the front", Color.GREEN, front.getPixel((130 * scale).toInt(), (120 * scale).toInt()))
        assertEquals("ink on the back", Color.RED, back.getPixel((130 * scale).toInt(), (120 * scale).toInt()))
        assertEquals("Picture", Color.GREEN, back.getPixel((130 * scale).toInt(), (150 * scale).toInt()))
    }

    fun testTheRedInkListShowsThePictureBehindAMark() {
        place(Color.GREEN, PictureFrame(100f, 100f, 60f, 60f), pdfPage)
        addRedStroke(pdfPage)

        val row = redMarkRow(PageRect(110f, 117f, 150f, 123f))

        // The box with its 24 point margin starts at (86, 93), 4 pixels to the point.
        assertEquals("ink", Color.RED, row.getPixel((130 - 86) * 4, (120 - 93) * 4))
        assertEquals("Picture", Color.GREEN, row.getPixel((130 - 86) * 4, (140 - 93) * 4))
        assertEquals("page", PAPER, row.getPixel((92 - 86) * 4, (96 - 93) * 4))
    }

    fun testTheRedInkListShowsAPageWideScanSharp() {
        // Black left of the page's middle, white right of it.
        val scan = Bitmap.createBitmap(2048, 2048, Bitmap.Config.ARGB_8888)
        Canvas(scan).apply {
            drawColor(Color.WHITE)
            drawRect(0f, 0f, 1024f, 2048f, Paint())
        }
        place(scan, PictureFrame(0f, 0f, 595f, 595f), pdfPage)

        val row = redMarkRow(PageRect(290f, 290f, 305f, 305f))

        val middle = (297.5f - 266f) * 4
        assertEquals("one point left of the edge", Color.BLACK, row.getPixel((middle - 4).toInt(), 40))
        assertEquals("one point right of the edge", Color.WHITE, row.getPixel((middle + 4).toInt(), 40))
    }

    // The picture the Red ink list draws for a mark in [box] on the PDF page.
    private fun redMarkRow(box: PageRect): Bitmap =
        runBlocking(Dispatchers.Main) {
            val page = documentPages(ink.pages, pageSizes).first { it.id == pdfPage }
            renderRedMarkPicture(pages, page, box, ink.overPage(pdfPage))
        }

    /** The two Snips of an Entry made from a loop round (100, 100) to (200, 180) on [page]. */
    private fun addLoop(page: PageId): List<Bitmap> {
        val at = PagePlacement(page, 0f, 0f, 1f, 595f, 842f)
        val density = context.resources.displayMetrics.density
        return added {
            ink.lasso.down(at, PagePoint(100f, 100f), density)
            listOf(PagePoint(200f, 100f), PagePoint(200f, 180f), PagePoint(100f, 180f)).forEach {
                ink.lasso.moveTo(at, it)
            }
            ink.lasso.up()
            adder.add(EntryKind.MISTAKE)
        }
    }

    // The front and the back as saved, once what [add] started has finished.
    private fun added(add: () -> Unit): List<Bitmap> =
        runBlocking(Dispatchers.Main) {
            add()
            withTimeout(ADD_LIMIT_MS) { while (adder.note is RevisionLogNote.Adding) delay(20) }
            val note = adder.note as RevisionLogNote.Added
            listOf(note.session.frontSnip(note.entry), note.session.backSnip(note.entry)).map {
                checkNotNull(BitmapFactory.decodeFile(it.toString()))
            }
        }

    private fun addRedStroke(page: PageId) =
        runBlocking(Dispatchers.Main) {
            val points = List(9) { StrokePoint(110f + it * 5, 120f, 1f, it * 10L) }
            val stroke = Stroke(StrokeId("red"), page, Tool.PEN, Color.RED, 6f, 1_760_000_000_000, points)
            ink.add(DrawnStroke(stroke, checkNotNull(stroke.toMesh())))
        }

    private fun place(
        color: Int,
        frame: PictureFrame,
        page: PageId,
    ) = place(Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }, frame, page)

    private fun place(
        image: Bitmap,
        frame: PictureFrame,
        page: PageId,
    ) = runBlocking(Dispatchers.Main) {
        val file = File(folder, "picture.png").apply { writeBytes(image.toPng()) }
        ink.place(file, "png", PictureSpot(page, frame))
    }

    // One yellow page, so the PDF can be told from white paper.
    private fun writePdf(file: File) {
        val pdf = PdfDocument()
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        page.canvas.drawColor(PAPER)
        pdf.finishPage(page)
        file.outputStream().use(pdf::writeTo)
        pdf.close()
    }

    // The colour at a page point, in a Snip of the loop from (100, 100), 4 pixels to the point.
    private fun Bitmap.at(
        x: Float,
        y: Float,
    ) = getPixel(((x - 100f) * 4).toInt(), ((y - 100f) * 4).toInt())

    private companion object {
        const val PAPER = Color.YELLOW
        const val ADD_LIMIT_MS = 20_000L
    }
}
