@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.viewer

import android.graphics.pdf.PdfDocument
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import com.rickphobia.ricknotes.MainActivity
import com.rickphobia.ricknotes.core.ink.PageBackground
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.inkfile.Chapter
import com.rickphobia.ricknotes.core.inkfile.InkFile
import com.rickphobia.ricknotes.core.inkfile.InkFileCodec
import com.rickphobia.ricknotes.core.session.PageRect
import com.rickphobia.ricknotes.core.touch.FingerGestures
import com.rickphobia.ricknotes.files.PdfEntry
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.DrawnStroke
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.ink.LassoSelection
import com.rickphobia.ricknotes.ink.PenMode
import com.rickphobia.ricknotes.ink.toMesh
import com.rickphobia.ricknotes.revisionlog.RevisionLogAdder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files

/**
 * Verifies that Move ([DocumentInk.lasso]'s `placing`) keeps the selection through a Chapter turn,
 * "+ Chapter" and a jump to another Chapter, and that without Move each of the three clears it.
 */
internal class ChapterMoveOnDeviceTest : InstrumentationTestCase() {
    private lateinit var activity: MainActivity
    private lateinit var folder: File
    private lateinit var pdf: File
    private lateinit var pages: PdfPages
    private lateinit var ink: DocumentInk
    private lateinit var chapters: ChapterNavigation
    private lateinit var scope: CoroutineScope

    override fun setUp() {
        super.setUp()
        val context = instrumentation.targetContext
        folder = Files.createTempDirectory(context.cacheDir.toPath(), "chapter-move").toFile()
        pdf = File(folder, "notes.pdf")
        writeTwoPagePdf(pdf)
        val first = PageId.ofPdfPage(0)
        val second = PageId.ofPdfPage(1)
        File(folder, "notes.pdf.ink.json").writeText(
            InkFileCodec.encode(
                InkFile.empty(2).copy(
                    notebook = PageBackground.LINED,
                    chapters = listOf(Chapter("Chapter 1", first), Chapter("Chapter 2", second)),
                ),
            ),
        )
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        activity = launchActivity(context.packageName, MainActivity::class.java, null)
    }

    override fun tearDown() {
        activity.finish()
        scope.cancel()
        folder.deleteRecursively()
        super.tearDown()
    }

    fun testMoveKeepsSelectionAcrossChapterTurn() =
        withNotebook {
            selectStroke(placing = true)
            tapButton("›")
            assertNotNull("turned to Chapter 2", findNode("Chapter 2"))
            assertNotNull("turn kept selection with Move on", selection())
        }

    fun testWithoutMoveChapterTurnClearsSelection() =
        withNotebook {
            selectStroke(placing = false)
            tapButton("›")
            assertNotNull("turned to Chapter 2", findNode("Chapter 2"))
            assertNull("turn cleared selection without Move", selection())
        }

    fun testMoveKeepsSelectionAcrossAddChapter() =
        withNotebook {
            selectStroke(placing = true)
            tapButton("+ Chapter")
            assertNotNull("added Chapter 3", findNode("Chapter 3"))
            assertNotNull("+ Chapter kept selection with Move on", selection())
        }

    fun testWithoutMoveAddChapterClearsSelection() =
        withNotebook {
            selectStroke(placing = false)
            tapButton("+ Chapter")
            assertNotNull("added Chapter 3", findNode("Chapter 3"))
            assertNull("+ Chapter cleared selection without Move", selection())
        }

    fun testMoveKeepsSelectionAcrossJumpToOtherChapter() =
        withNotebook {
            selectStroke(placing = true)
            instrumentation.runOnMainSync { chapters.jumpTo(PageId.ofPdfPage(1)) }
            SystemClock.sleep(SETTLE_MS)
            assertNotNull("jumped to Chapter 2", findNode("Chapter 2"))
            assertNotNull("jump kept selection with Move on", selection())
        }

    fun testWithoutMoveJumpToOtherChapterClearsSelection() =
        withNotebook {
            selectStroke(placing = false)
            instrumentation.runOnMainSync { chapters.jumpTo(PageId.ofPdfPage(1)) }
            SystemClock.sleep(SETTLE_MS)
            assertNotNull("jumped to Chapter 2", findNode("Chapter 2"))
            assertNull("jump cleared selection without Move", selection())
        }

    private fun withNotebook(check: () -> Unit) {
        pages = PdfPages(pdf)
        val sizes = runBlocking { pages.open() }
        ink = DocumentInk.open(pdf, pageCount = sizes.size)
        chapters = ChapterNavigation()
        val entry = PdfEntry(pdf.path, "", pdf.name)
        val adder = RevisionLogAdder(entry, null, pages, sizes, ink, scope)
        val redInk = RedInk(pages, sizes, ink, null, adder)
        val document =
            OpenDocument(
                pages = pages,
                pageSizes = sizes,
                path = pdf.path,
                positions = EmptyPositions,
                chapters = chapters,
                ink = ink,
                fingerGestures = FingerGestures(),
                openDropped = {},
                sharedImage = null,
                redInk = redInk,
                switches = TabSwitches(),
                onPaste = {},
                penMode = { PenMode.Lasso },
            )
        instrumentation.runOnMainSync { activity.setContent { MaterialTheme { chapters.Pages(document) } } }
        waitUntil { findButton("›") != null }
        SystemClock.sleep(SETTLE_MS)
        check()
        instrumentation.runOnMainSync {
            adder.release()
            ink.close()
        }
        pages.close()
        waitUntil { !InkSessions.isOpen(pdf) }
    }

    private fun selectStroke(placing: Boolean) {
        val stroke =
            Stroke(
                StrokeId("s1"),
                PageId.ofPdfPage(0),
                Tool.PEN,
                PenColour.BLACK.argb,
                2f,
                1L,
                listOf(StrokePoint(50f, 50f, 0.5f, 0), StrokePoint(120f, 50f, 0.5f, 8)),
            )
        val mesh = checkNotNull(stroke.toMesh())
        val box = PageRect(49f, 49f, 121f, 51f)
        val selection = LassoSelection(stroke.pageId, setOf(stroke.id), box, box)
        instrumentation.runOnMainSync {
            ink.add(DrawnStroke(stroke, mesh))
            ink.lasso.clear(selection)
            ink.lasso.placing = placing
        }
        SystemClock.sleep(SETTLE_MS)
    }

    private fun selection(): LassoSelection? {
        var result: LassoSelection? = null
        instrumentation.runOnMainSync { result = ink.lasso.selection }
        return result
    }

    private fun tapButton(label: String) {
        val node = checkNotNull(findButton(label)) { "no button $label" }
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        SystemClock.sleep(SETTLE_MS)
    }

    private fun findButton(label: String): AccessibilityNodeInfo? =
        findNode(label)?.let { found -> generateSequence(found) { it.parent }.firstOrNull { it.isClickable } }

    private fun findNode(label: String): AccessibilityNodeInfo? {
        val root = instrumentation.uiAutomation.rootInActiveWindow ?: return null
        return nodes(root).firstOrNull { label == it.text?.toString() || label == it.contentDescription?.toString() }
    }

    private fun nodes(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> =
        sequenceOf(node) + (0 until node.childCount).asSequence().mapNotNull(node::getChild).flatMap(::nodes)

    private fun waitUntil(done: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + WAIT_MS
        while (!done() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(POLL_MS)
    }

    private fun writeTwoPagePdf(file: File) {
        val doc = PdfDocument()
        repeat(2) { doc.finishPage(doc.startPage(PdfDocument.PageInfo.Builder(595, 842, it + 1).create())) }
        file.outputStream().use(doc::writeTo)
        doc.close()
    }

    private object EmptyPositions : ReadingPositions {
        override fun load(documentPath: String): ReadingPosition? = null

        override fun save(
            documentPath: String,
            position: ReadingPosition,
        ) = Unit

        override fun delete(documentPath: String) = Unit
    }

    private companion object {
        const val SETTLE_MS = 400L
        const val WAIT_MS = 5_000L
        const val POLL_MS = 100L
    }
}
