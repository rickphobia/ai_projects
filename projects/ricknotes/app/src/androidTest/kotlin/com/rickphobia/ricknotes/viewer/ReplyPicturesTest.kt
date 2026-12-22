@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.viewer

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.core.graphics.createBitmap
import com.rickphobia.ricknotes.MainActivity
import com.rickphobia.ricknotes.core.scratch.Replies
import com.rickphobia.ricknotes.core.scratch.Reply
import com.rickphobia.ricknotes.ink.SaveThread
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
        return Replies(pdf.toPath()).look().replies.last()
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

    private fun load(reply: Reply): Bitmap? =
        runBlocking { ReplyPictures.load(checkNotNull(reply.picture), reply.size?.sampling() ?: 1) }

    fun testAPictureIsDecodedAndAWideOneSmaller() {
        val shown = load(put("1-1.png", png(300, 200)))
        assertEquals(300, shown?.width)
        assertEquals(Color.RED, shown?.getPixel(299, 199))
        assertEquals(1000, load(put("1-1.png", png(4000, 100)))?.width)
        val deep = load(put("1-1.png", png(301, 200, Bitmap.Config.RGBA_F16)))
        assertEquals(Bitmap.Config.ARGB_8888, deep?.config)
    }

    fun testHalfAPictureIsNoneUntilTheRestArrives() {
        val whole = png(300, 200)
        // Not its very end: without only the closing checksum and marker, every pixel is there.
        for (length in listOf(0, 10, 40, whole.size / 2, whole.size * 3 / 4)) {
            assertNull("$length bytes", load(put("1-1.png", whole.copyOf(length))))
        }
        val zeros = ByteArray(whole.size).also { whole.copyInto(it, 0, 0, whole.size / 2) }
        assertNull("the rest still empty", load(put("1-1.png", zeros)))
        assertNotNull(load(put("1-1.png", whole)))
    }

    // As the panel does it: from the message, to the words, to the picture, as the sync brings each.
    fun testTheShelfShowsWhatItCanAndTheNewestInView() {
        val activity = launchActivity(instrumentation.targetContext.packageName, MainActivity::class.java, null)
        try {
            put("1-1.png", png(1000, 1500))
            put("1-2.png", png(1000, 1500))
            put("1-3.png", png(300, 200).copyOf(100))
            pdf.writeText("a Document")
            val pad = OpenPad(pdf.toPath(), SaveThread)
            pad.pad.newQuestion()
            File(folder, "Week 3.pdf.scratch/1.json").writeText("saved")
            instrumentation.runOnMainSync {
                activity.setContent {
                    Column(Modifier.safeDrawingPadding()) { ReplyShelf(ReplyShelfState(pdf.path), pad, 1) }
                }
            }
            find("Can’t show this reply. It may still be syncing.")
            put("1-3.md", "Try V = IR.".toByteArray())
            find("Try V = IR.")
            put("1-3.png", png(300, 200))
            find("Q1 · reply 3", picture = true)
            put("1-4.png", png(10, 5000))
            find("This picture is too big to show here.")
            put("1-5.png", png(1000, 1500))
            val top = find("Q1 · reply 5")
            val title = find("▾ Claude’s replies · 5")
            assertTrue("$top right below $title", top.top - title.bottom in 0..MAX_GAP_PX)
        } finally {
            activity.finish()
        }
    }

    private fun find(
        text: String,
        picture: Boolean = false,
    ): Rect {
        val deadline = SystemClock.uptimeMillis() + WAIT_MS
        while (SystemClock.uptimeMillis() < deadline) {
            instrumentation.uiAutomation.rootInActiveWindow
                ?.let(::nodes)
                ?.firstOrNull { (if (picture) it.contentDescription else it.text)?.toString() == text }
                ?.let { node -> return Rect().also(node::getBoundsInScreen) }
            SystemClock.sleep(POLL_MS)
        }
        throw AssertionError("never saw $text")
    }

    private fun nodes(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> =
        sequenceOf(node) + (0 until node.childCount).asSequence().mapNotNull(node::getChild).flatMap(::nodes)

    private companion object {
        const val WAIT_MS = 10_000L
        const val POLL_MS = 100L
        const val MAX_GAP_PX = 20
    }
}
