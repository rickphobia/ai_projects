@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.test.InstrumentationTestCase
import androidx.core.graphics.createBitmap
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.scratch.Asked
import com.rickphobia.ricknotes.core.scratch.AskedLink
import com.rickphobia.ricknotes.core.scratch.AskedQuestions
import com.rickphobia.ricknotes.core.scratch.Question
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files

// Runs on Android because only it can decode a picture and lay out text.
class AskedHeadTest : InstrumentationTestCase() {
    private lateinit var folder: File

    override fun setUp() {
        super.setUp()
        folder = Files.createTempDirectory(instrumentation.targetContext.cacheDir.toPath(), "asked").toFile()
    }

    override fun tearDown() {
        folder.deleteRecursively()
        super.tearDown()
    }

    private fun asked(
        picture: ByteArray?,
        words: String?,
    ): Asked {
        val pdf = File(folder, "Week 3.pdf")
        val files = File(folder, "Week 3.pdf.scratch/asked").apply { mkdirs() }
        picture?.let { File(files, "1000.png").writeBytes(it) }
        words?.let { File(files, "1000.md").writeText(it) }
        return AskedQuestions(pdf.toPath()).look().single()
    }

    /** [width] by [height] pixels, all red. */
    private fun png(
        width: Int,
        height: Int,
    ): ByteArray =
        java.io
            .ByteArrayOutputStream()
            .also { out ->
                val red = createBitmap(width, height).apply { eraseColor(Color.RED) }
                red.compress(Bitmap.CompressFormat.PNG, 100, out)
            }.toByteArray()

    private fun load(asked: Asked?) = runBlocking { AskedHead.load(asked, "can't be shown") }

    /** What Done sends: the page with [head] in its top [headPt], and a blue stroke 50 points below that. */
    private fun sent(
        head: AskedHead,
        headPt: Float,
    ): Bitmap {
        val points = List(20) { StrokePoint(100f + 10 * it, headPt + 50, 1f, 10L * it) }
        val stroke = Stroke(StrokeId("a"), PageId.ofPdfPage(0), Tool.PEN, Color.BLUE, 6f, 1L, points)
        val png =
            checkNotNull(questionPicture(Question(1, headPt + 842, listOf(stroke), AskedLink(1000, headPt)), head))
        return BitmapFactory.decodeByteArray(png, 0, png.size)
    }

    private fun Bitmap.at(
        xPt: Float,
        yPt: Float,
    ) = getPixel((xPt * 2).toInt(), (yPt * 2).toInt())

    private fun Bitmap.hasInk(
        fromPt: Int,
        toPt: Int,
    ) = (fromPt * 2 until toPt * 2).any { y -> (0 until width).any { getPixel(it, y) == Color.BLACK } }

    fun testTheSentPageHoldsThePictureAndTheInkBelowIt() {
        val head = load(asked(png(1573, 400), "Find V."))
        assertEquals(595f * 400 / 1573, head.heightPt, 0.5f)
        val page = sent(head, head.heightPt)
        assertEquals(Color.RED, page.at(5f, 5f))
        assertEquals(Color.RED, page.at(590f, head.heightPt - 3))
        assertEquals(Color.WHITE, page.at(5f, head.heightPt + 5))
        assertEquals(Color.BLUE, page.at(200f, head.heightPt + 50))
    }

    fun testAPictureThatCameLateStaysInTheSpaceTheInkWasBegunUnder() {
        val page = sent(load(asked(png(600, 600), null)), 100f)
        assertEquals(Color.RED, page.at(297f, 95f))
        assertEquals("not stretched", Color.WHITE, page.at(200f, 50f))
        assertEquals(Color.WHITE, page.at(297f, 110f))
    }

    fun testABrokenPictureShowsTheWordsAndNothingShowsAMessage() {
        val whole = png(600, 300)
        for (item in listOf(asked(whole.copyOf(whole.size / 2), "Find V."), asked(byteArrayOf(1), "Find V."), null)) {
            val head = load(item)
            assertTrue(head.heightPt in 50f..100f)
            assertTrue(sent(head, head.heightPt).hasInk(10, head.heightPt.toInt()))
        }
    }

    /** Whether loading [asked] from the main thread keeps that thread busy until it is done. */
    private fun holdsUpThePen(asked: Asked): Boolean {
        var heldUp = true
        lateinit var loading: Deferred<AskedHead>
        instrumentation.runOnMainSync {
            // Runs here until it first leaves this thread, so it is done by now only if it never did.
            val start = CoroutineStart.UNDISPATCHED
            loading = CoroutineScope(Dispatchers.Main).async(start = start) { AskedHead.load(asked, "can't be shown") }
            heldUp = loading.isCompleted
        }
        assertTrue("it was read", runBlocking { loading.await() }.heightPt > 100)
        return heldUp
    }

    fun testAPictureIsReadOffTheMainThread() = assertFalse(holdsUpThePen(asked(png(1573, 2000), null)))

    fun testWordsAreLaidOutOffTheMainThread() =
        assertFalse(holdsUpThePen(asked(null, List(1_000) { "Line $it of the question." }.joinToString("\n"))))

    fun testLongWordsMakeATallHeadAndAreAllThere() {
        val head = load(asked(null, List(60) { "Line $it of the question." }.joinToString("\n")))
        assertTrue(head.heightPt > 842)
        assertTrue(sent(head, head.heightPt).hasInk(head.heightPt.toInt() - 60, head.heightPt.toInt()))
    }
}
