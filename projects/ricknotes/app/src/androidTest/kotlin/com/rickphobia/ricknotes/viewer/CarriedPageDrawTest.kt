@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.viewer

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.os.SystemClock
import android.test.InstrumentationTestCase
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import com.rickphobia.ricknotes.MainActivity
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PagePlacement
import com.rickphobia.ricknotes.core.ink.PagePoint
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.PictureFrame
import com.rickphobia.ricknotes.core.ink.PictureSpot
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.files.PdfEntry
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.DrawnStroke
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.ink.LassoSelection
import com.rickphobia.ricknotes.ink.toMesh
import com.rickphobia.ricknotes.revisionlog.RevisionLogAdder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color as ComposeColor

/**
 * Checks pixels drawn by the real [PageOverlay]: a stroke and Picture carried from the first page
 * to the second show on one page only before the pen lifts, after the lift, and back on the first
 * after a cancel.
 */
internal class CarriedPageDrawTest : InstrumentationTestCase() {
    private lateinit var activity: MainActivity
    private lateinit var folder: File
    private lateinit var pdf: File
    private lateinit var pages: PdfPages
    private lateinit var ink: DocumentInk
    private lateinit var scope: CoroutineScope

    @Volatile private var firstRect = Rect()

    @Volatile private var secondRect = Rect()

    override fun setUp() {
        super.setUp()
        val context = instrumentation.targetContext
        folder = Files.createTempDirectory(context.cacheDir.toPath(), "carried-draw").toFile()
        pdf = File(folder, "pages.pdf")
        writeTwoPagePdf(pdf)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        activity = launchActivity(context.packageName, MainActivity::class.java, null)
    }

    override fun tearDown() {
        activity.finish()
        scope.cancel()
        folder.deleteRecursively()
        super.tearDown()
    }

    fun testCarriedStrokeAndPictureShowOnOnePageOnlyThroughDragAndLift() =
        onTwoOverlays {
            assertOnlyOnFirst("before drag")

            carryToSecond()
            assertOnlyOnSecond("while carried before lift")

            instrumentation.runOnMainSync { ink.lasso.up() }
            assertOnlyOnSecond("after lift")
        }

    fun testCancelledCarryReturnsStrokeAndPictureToFirstPageOnly() =
        onTwoOverlays {
            carryToSecond()
            assertOnlyOnSecond("while carried before cancel")

            instrumentation.runOnMainSync { ink.lasso.cancel() }
            assertOnlyOnFirst("after cancel")
        }

    private fun onTwoOverlays(check: () -> Unit) {
        pages = PdfPages(pdf)
        val sizes = runBlocking { pages.open() }
        ink = DocumentInk.open(pdf, pageCount = sizes.size)
        val page1 = DocumentPage(FIRST.pageId, PageSize(PAGE_W, PAGE_H), pdfIndex = 0, background = null)
        val page2 = DocumentPage(SECOND.pageId, PageSize(PAGE_W, PAGE_H), pdfIndex = 1, background = null)
        val adder = RevisionLogAdder(PdfEntry(pdf.path, "", pdf.name), null, pages, sizes, ink, scope)
        val redInk = RedInk(pages, sizes, ink, null, adder)
        addRedStrokeAndGreenPicture()
        instrumentation.runOnMainSync {
            activity.setContent {
                MaterialTheme {
                    val renderer = remember { CanvasStrokeRenderer.create() }
                    val density = LocalDensity.current
                    val w = with(density) { PAGE_W.toDp() }
                    val h = with(density) { PAGE_H.toDp() }
                    Column {
                        Box(
                            Modifier
                                .size(w, h)
                                .background(ComposeColor.White)
                                .onGloballyPositioned { c ->
                                    val p = c.positionInWindow()
                                    val x = p.x.roundToInt()
                                    val y = p.y.roundToInt()
                                    firstRect = Rect(x, y, x + PAGE_W, y + PAGE_H)
                                },
                        ) { PageOverlay(ink, redInk, page1, renderer) }
                        Box(
                            Modifier
                                .size(w, h)
                                .background(ComposeColor.White)
                                .onGloballyPositioned { c ->
                                    val p = c.positionInWindow()
                                    val x = p.x.roundToInt()
                                    val y = p.y.roundToInt()
                                    secondRect = Rect(x, y, x + PAGE_W, y + PAGE_H)
                                },
                        ) { PageOverlay(ink, redInk, page2, renderer) }
                    }
                }
            }
        }
        waitUntil { firstRect.width() == PAGE_W && secondRect.width() == PAGE_W }
        check()
        instrumentation.runOnMainSync {
            adder.release()
            ink.close()
        }
        pages.close()
        waitUntil { !InkSessions.isOpen(pdf) }
    }

    private fun addRedStrokeAndGreenPicture() {
        val stroke =
            Stroke(
                StrokeId("red-1"),
                FIRST.pageId,
                Tool.PEN,
                PenColour.RED.argb,
                widthPt = 16f,
                drawnAtMs = 1L,
                points = listOf(StrokePoint(80f, 90f, 1f, 0), StrokePoint(280f, 90f, 1f, 10)),
            )
        val mesh = checkNotNull(stroke.toMesh())
        val imageFile = File(folder, "green.png")
        val green = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        imageFile.outputStream().use { green.compress(Bitmap.CompressFormat.PNG, 100, it) }
        green.recycle()
        instrumentation.runOnMainSync { ink.add(DrawnStroke(stroke, mesh)) }
        runBlocking(Dispatchers.Main) {
            ink.place(imageFile, "png", PictureSpot(FIRST.pageId, PictureFrame(100f, 140f, 80f, 80f)))
        }
    }

    private fun carryToSecond() {
        val density = activity.resources.displayMetrics.density
        var selected: LassoSelection? = null
        var moving = false
        instrumentation.runOnMainSync {
            ink.lasso.down(FIRST, PagePoint(40f, 40f), density)
            ink.lasso.moveTo(FIRST, PagePoint(320f, 40f))
            ink.lasso.moveTo(FIRST, PagePoint(320f, 260f))
            ink.lasso.moveTo(FIRST, PagePoint(40f, 260f))
            ink.lasso.up()
            selected = ink.lasso.selection
            // The selection box wraps only its strokes (y 82..98 plus 6 pt), not the Picture.
            ink.lasso.down(FIRST, PagePoint(150f, 90f), density)
            ink.lasso.moveTo(SECOND, PagePoint(150f, 150f))
            moving = ink.lasso.isMoving
        }
        val picked = selected
        assertEquals("expected selected stroke in $picked", setOf(StrokeId("red-1")), picked?.ids)
        assertEquals("expected selected Picture in $picked", 1, picked?.pictures?.size)
        assertTrue("expected Lasso to be moving selection after drag", moving)
    }

    private fun assertOnlyOnFirst(whenLabel: String) =
        waitForPixels(whenLabel) { first, second ->
            first.first > 0 && first.second > 0 && second.first == 0 && second.second == 0
        }

    private fun assertOnlyOnSecond(whenLabel: String) =
        waitForPixels(whenLabel) { first, second ->
            first.first == 0 && first.second == 0 && second.first > 0 && second.second > 0
        }

    private fun waitForPixels(
        label: String,
        ok: (Pair<Int, Int>, Pair<Int, Int>) -> Boolean,
    ) {
        val deadline = SystemClock.uptimeMillis() + WAIT_MS
        var last = (0 to 0) to (0 to 0)
        while (SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(POLL_MS)
            val shot = instrumentation.uiAutomation.takeScreenshot()?.copy(Bitmap.Config.ARGB_8888, false) ?: continue
            val first = countRedAndGreen(shot, firstRect)
            val second = countRedAndGreen(shot, secondRect)
            shot.recycle()
            last = first to second
            if (ok(first, second)) return
        }
        fail("$label: unexpected pixels first(red,green)=${last.first} second(red,green)=${last.second}")
    }

    private fun countRedAndGreen(
        bitmap: Bitmap,
        rect: Rect,
    ): Pair<Int, Int> {
        var red = 0
        var green = 0
        val left = rect.left.coerceIn(0, bitmap.width)
        val right = rect.right.coerceIn(0, bitmap.width)
        val top = rect.top.coerceIn(0, bitmap.height)
        val bottom = rect.bottom.coerceIn(0, bitmap.height)
        for (y in top until bottom step 2) {
            for (x in left until right step 2) {
                val p = bitmap.getPixel(x, y)
                if (Color.red(p) > 180 && Color.green(p) < 80 && Color.blue(p) < 80) red++
                if (Color.green(p) > 180 && Color.red(p) < 80 && Color.blue(p) < 80) green++
            }
        }
        return red to green
    }

    private fun waitUntil(done: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + WAIT_MS
        while (!done() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(POLL_MS)
    }

    private fun writeTwoPagePdf(file: File) {
        val doc = PdfDocument()
        repeat(2) { doc.finishPage(doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, it + 1).create())) }
        file.outputStream().use(doc::writeTo)
        doc.close()
    }

    private companion object {
        const val PAGE_W = 400
        const val PAGE_H = 300
        const val WAIT_MS = 3_000L
        const val POLL_MS = 100L
        val FIRST = PagePlacement(PageId.ofPdfPage(0), 0f, 0f, 1f, PAGE_W.toFloat(), PAGE_H.toFloat())
        val SECOND = PagePlacement(PageId.ofPdfPage(1), 0f, PAGE_H.toFloat(), 1f, PAGE_W.toFloat(), PAGE_H.toFloat())
    }
}
