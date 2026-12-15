@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.export

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.test.AndroidTestCase
import com.rickphobia.ricknotes.core.export.ExportPlan
import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Paper
import com.rickphobia.ricknotes.core.ink.Picture
import com.rickphobia.ricknotes.core.ink.PictureId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.inkfile.InkPage
import com.rickphobia.ricknotes.core.session.DocumentSnapshot
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

// Runs on Android so the real Jetpack Ink meshes, Picture decoder and PDF renderer all participate.
class InkExportTest : AndroidTestCase() {
    fun testSaveFivePagesWithInk() {
        val folder = Files.createTempDirectory(context.cacheDir.toPath(), "fixture").toFile()
        try {
            val document = fixture(folder)
            val exported = runBlocking { exportWithInk(context, document, ExportPurpose.ShareSheet) {} }
            val output = ByteArrayOutputStream()
            saveCopy(exported) { output }
            assertTrue(exported.readBytes().contentEquals(output.toByteArray()))
            val saved = File(folder, copyName(document.pdf))
            saved.writeBytes(output.toByteArray())
            checkPages(saved)
        } finally {
            folder.deleteRecursively()
        }
    }

    private fun fixture(folder: File): ExportDocument {
        PDFBoxResourceLoader.init(context)
        val pdf = File(folder, "Week 3.pdf")
        PDDocument().use {
            it.addPage(PDPage(PDRectangle(300f, 400f)))
            it.addPage(PDPage(PDRectangle(350f, 400f)))
            it.save(pdf)
        }
        val image = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        image.eraseColor(Color.BLUE)
        File(folder, "blue.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val pages =
            listOf(
                InkPage(PageId("before"), PageBackground.BLANK),
                InkPage(PageId.ofPdfPage(0)),
                InkPage(PageId("middle"), PageBackground.BLANK),
                InkPage(PageId.ofPdfPage(1)),
                InkPage(PageId("after"), PageBackground.BLANK),
            )
        val strokes =
            pages.mapIndexed { index, page ->
                val y = 40f + index * 20f
                Stroke(
                    StrokeId("line-$index"),
                    page.id,
                    Tool.PEN,
                    Color.BLACK,
                    8f,
                    0L,
                    listOf(StrokePoint(20f, y, 1f, 0L), StrokePoint(100f, y, 1f, 30L)),
                )
            }
        val picture = Picture(PictureId("blue"), pages[2].id, "blue.png", 120f, 120f, 40f, 40f)
        val snapshot =
            DocumentSnapshot(2, pages, strokes, listOf(picture), inkUnreadable = false, conflictWaiting = false)
        return ExportDocument(pdf, folder, ExportPlan.of(snapshot, inkWanted = true) as ExportPlan.WithInk)
    }

    private fun checkPages(saved: File) {
        val widths = listOf(Paper.WIDTH_PT, 300, Paper.WIDTH_PT, 350, Paper.WIDTH_PT)
        PdfRenderer(ParcelFileDescriptor.open(saved, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
            assertEquals(5, renderer.pageCount)
            widths.forEachIndexed { index, width ->
                renderer.openPage(index).use { page ->
                    assertEquals(width, page.width)
                    val pixels = Bitmap.createBitmap(width, page.height, Bitmap.Config.ARGB_8888)
                    pixels.eraseColor(Color.WHITE)
                    page.render(pixels, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    // All five backgrounds are white. Each stroke has its own row, independent of the Picture.
                    widths.indices.forEach { row ->
                        assertEquals(if (row == index) Color.BLACK else Color.WHITE, pixels.getPixel(60, 40 + row * 20))
                    }
                    assertEquals(if (index == 2) Color.BLUE else Color.WHITE, pixels.getPixel(140, 140))
                    pixels.recycle()
                }
            }
        }
    }
}
