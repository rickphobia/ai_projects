@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.test.AndroidTestCase
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.snip.SnipRegion
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files

/** Verifies frozen page Ask drawing both while [PdfPages] is open and after it (and ink) are closed. */
internal class PageToAskOnDeviceTest : AndroidTestCase() {
    private lateinit var folder: File
    private lateinit var pdf: File

    override fun setUp() {
        super.setUp()
        folder = Files.createTempDirectory(context.cacheDir.toPath(), "page-to-ask").toFile()
        pdf = File(folder, "Week 1.pdf").also(::writePdfWithDarkSpot)
    }

    override fun tearDown() {
        folder.deleteRecursively()
        super.tearDown()
    }

    fun testDrawAfterPagesClosedOpensOwnPdfAndDrawsPage() {
        val ink = DocumentInk.open(pdf, pageCount = 1)
        val pages = PdfPages(pdf)
        var pagesClosed = false
        var inkClosed = false
        try {
            val sizes = runBlocking { pages.open() }
            val page = documentPages(ink.pages, sizes).single()
            val over = ink.overPage(PageId.ofPdfPage(0))
            val source = PageAskSource(pages, pdf, page, pageNumber = 1, over)
            val frozen = freezePageAsk(source, PageRect(100f, 100f, 200f, 200f), liftedMs = 1_000L) { true }

            pages.close()
            pagesClosed = true
            ink.close()
            inkClosed = true

            val png = checkNotNull(frozen.draw())
            assertPagePicture(png, page.size)
        } finally {
            if (!pagesClosed) pages.close()
            if (!inkClosed) ink.close()
        }
    }

    fun testDrawWhilePagesOpenUsesShownPages() {
        val ink = DocumentInk.open(pdf, pageCount = 1)
        val pages = PdfPages(pdf)
        try {
            val sizes = runBlocking { pages.open() }
            val page = documentPages(ink.pages, sizes).single()
            val over = ink.overPage(PageId.ofPdfPage(0))
            val source = PageAskSource(pages, pdf, page, pageNumber = 1, over)
            val frozen = freezePageAsk(source, PageRect(100f, 100f, 200f, 200f), liftedMs = 1_000L) { true }

            val png = checkNotNull(frozen.draw())
            assertPagePicture(png, page.size)
            // The shown renderer stays usable after drawing.
            val again = runBlocking { pages.render(0, page.size, page.size.widthPt) }
            assertEquals(page.size.widthPt, again.width)
        } finally {
            pages.close()
            ink.close()
        }
    }

    private fun assertPagePicture(
        png: ByteArray,
        size: PageSize,
    ) {
        val whole = checkNotNull(SnipRegion.of(PageRect(0f, 0f, size.widthPt.toFloat(), size.heightPt.toFloat()), size))
        val bitmap = checkNotNull(BitmapFactory.decodeByteArray(png, 0, png.size))
        try {
            assertEquals(whole.region.width, bitmap.width)
            assertEquals(whole.region.height, bitmap.height)
            val scale = whole.pixelsPerPoint(size)
            assertEquals("dark spot drawn", Color.BLACK, bitmap.at(150f, 150f, scale))
            assertEquals("white paper outside spot", Color.WHITE, bitmap.at(40f, 40f, scale))
        } finally {
            bitmap.recycle()
        }
    }

    private fun Bitmap.at(
        xPt: Float,
        yPt: Float,
        scale: Float,
    ) = getPixel((xPt * scale).toInt(), (yPt * scale).toInt())

    private fun writePdfWithDarkSpot(file: File) {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        page.canvas.drawColor(Color.WHITE)
        page.canvas.drawRect(100f, 100f, 200f, 200f, Paint().apply { color = Color.BLACK })
        doc.finishPage(page)
        file.outputStream().use(doc::writeTo)
        doc.close()
    }
}
