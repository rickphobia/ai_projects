@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.viewer

import android.graphics.Bitmap
import android.graphics.Color
import android.test.InstrumentationTestCase
import androidx.core.graphics.createBitmap
import com.rickphobia.ricknotes.core.scratch.Replies
import com.rickphobia.ricknotes.core.scratch.Reply
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files

// Runs on Android because only it can decode a picture.
class ReplyPicturesTest : InstrumentationTestCase() {
    private lateinit var folder: File
    private val pdf get() = File(folder, "Week 3.pdf")

    override fun setUp() {
        super.setUp()
        folder = Files.createTempDirectory(instrumentation.targetContext.cacheDir.toPath(), "replies").toFile()
    }

    override fun tearDown() {
        folder.deleteRecursively()
        super.tearDown()
    }

    private fun put(
        name: String,
        content: ByteArray,
    ): Reply {
        File(folder, "Week 3.pdf.scratch/replies").apply { mkdirs() }.resolve(name).writeBytes(content)
        return Replies(pdf.toPath()).look().replies.single()
    }

    private fun png(
        width: Int,
        height: Int,
        config: Bitmap.Config = Bitmap.Config.ARGB_8888,
    ): ByteArray {
        val picture = createBitmap(width, height, config).apply { eraseColor(Color.RED) }
        return java.io
            .ByteArrayOutputStream()
            .also {
                picture.compress(
                    Bitmap.CompressFormat.PNG,
                    100,
                    it,
                )
            }.toByteArray()
    }

    private fun load(reply: Reply) = runBlocking { ReplyPictures.load(reply) }

    fun testAPictureIsDecodedAndAWideOneSmaller() {
        val shown = load(put("1-1.png", png(300, 200))) as ReplyContent.Picture
        assertEquals(300, shown.bitmap?.width)
        assertEquals(Color.RED, shown.bitmap?.getPixel(299, 199))
        val wide = load(put("1-1.png", png(4000, 100))) as ReplyContent.Picture
        assertEquals(1000, wide.bitmap?.width)
        val deep = load(put("1-1.png", png(301, 200, Bitmap.Config.RGBA_F16))) as ReplyContent.Picture
        assertEquals(Bitmap.Config.ARGB_8888, deep.bitmap?.config)
    }

    fun testHalfAPictureIsAMessageUntilTheRestArrives() {
        val whole = png(300, 200)
        // Not its very end: without only the closing checksum and marker, every pixel is there.
        for (length in listOf(0, 10, 40, whole.size / 2, whole.size * 3 / 4)) {
            assertEquals("$length bytes", ReplyContent.Unreadable, load(put("1-1.png", whole.copyOf(length))))
        }
        val zeros = ByteArray(whole.size).also { whole.copyInto(it, 0, 0, whole.size / 2) }
        assertEquals("the rest still empty", ReplyContent.Unreadable, load(put("1-1.png", zeros)))
        assertTrue(load(put("1-1.png", whole)) is ReplyContent.Picture)
    }

    fun testTheTextStandsInForAPictureThatCannotBeShown() {
        val words = ReplyContent.Words("Try V = IR.")
        assertEquals(words, load(put("1-1.md", "Try V = IR.".toByteArray())))
        assertEquals(words, load(put("1-1.png", "not a picture".toByteArray())))
        assertEquals(words, load(put("1-1.png", png(10, 5000))))
        assertTrue(load(put("1-1.png", png(300, 200))) is ReplyContent.Picture)
    }

    fun testAPictureTooBigToShowSaysSo() {
        assertEquals(ReplyContent.TooBig, load(put("1-1.png", png(10, 5000))))
    }
}
