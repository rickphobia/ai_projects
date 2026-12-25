@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.panes

import android.graphics.pdf.PdfDocument
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import com.rickphobia.ricknotes.MainActivity
import com.rickphobia.ricknotes.core.ink.FavouritePens
import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import com.rickphobia.ricknotes.core.layout.Layout
import com.rickphobia.ricknotes.core.layout.TabPosition
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.core.touch.FingerGestures
import com.rickphobia.ricknotes.settings.CourseFoldersSetting
import com.rickphobia.ricknotes.settings.LayoutSetting
import com.rickphobia.ricknotes.viewer.DocumentSettings
import com.rickphobia.ricknotes.viewer.ReadingPosition
import com.rickphobia.ricknotes.viewer.ReadingPositions
import com.rickphobia.ricknotes.viewer.SharedImage
import java.io.File

// The Document screen on a Study folder of its own, driven by changing the Layout as a tap would.
abstract class PaneScreenTestCase : InstrumentationTestCase() {
    protected lateinit var folder: File
    protected lateinit var activity: MainActivity
    internal lateinit var layout: LayoutSetting<*>
    internal val shared = mutableStateOf<SharedImage?>(null)
    internal var gestures = FingerGestures()

    override fun setUp() {
        super.setUp()
        folder = File(instrumentation.targetContext.cacheDir, "panes-${SystemClock.uptimeMillis()}")
        assertTrue(folder.mkdirs())
        listOf(FIRST, SECOND, THIRD).forEach { writePdf(it, pages = 1) }
        writePdf(LONG, pages = 8)
        layout = LayoutSetting(MemorySettings())
    }

    override fun tearDown() {
        folder.deleteRecursively()
        super.tearDown()
    }

    // The Document screen on [opened], which is [FIRST] in one Pane unless named.
    protected fun onPanes(
        opened: Layout.() -> Layout = { open(FIRST, TOP) },
        test: () -> Unit,
    ) {
        activity = launchActivity(instrumentation.targetContext.packageName, MainActivity::class.java, null)
        try {
            layout.change(opened)
            val context = context()
            instrumentation.runOnMainSync { activity.setContent { PaneScreen(context, shared.value) } }
            SystemClock.sleep(SETTLE_MS)
            test()
        } finally {
            activity.finish()
            SystemClock.sleep(SETTLE_MS)
        }
    }

    protected fun change(change: Layout.() -> Layout) {
        instrumentation.runOnMainSync { layout.change(change) }
        SystemClock.sleep(SETTLE_MS)
    }

    protected fun button(label: String) = buttons(label).first()

    // Waits for it: on a slow start the window comes a while after the activity.
    protected fun buttons(label: String): List<AccessibilityNodeInfo> {
        val deadline = SystemClock.uptimeMillis() + SHOWN_BY_MS
        while (SystemClock.uptimeMillis() < deadline) {
            findAll(label).takeIf { it.isNotEmpty() }?.let { found -> return found.map(::clickable) }
            SystemClock.sleep(POLL_MS)
        }
        throw AssertionError("no $label")
    }

    private fun clickable(node: AccessibilityNodeInfo) = generateSequence(node) { it.parent }.first { it.isClickable }

    protected fun find(label: String): AccessibilityNodeInfo? = findAll(label).firstOrNull()

    private fun findAll(label: String): List<AccessibilityNodeInfo> =
        instrumentation.uiAutomation.rootInActiveWindow?.let(::nodes).orEmpty().toList().filter {
            label == it.text?.toString() || label == it.contentDescription?.toString()
        }

    // Compose doesn't answer Android's own search by text.
    private fun nodes(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> =
        sequenceOf(node) + (0 until node.childCount).asSequence().mapNotNull(node::getChild).flatMap(::nodes)

    private fun context(): PaneContext {
        val courses = CourseFoldersSetting(MemorySettings())
        return PaneContext(
            studyFolder = folder.path,
            layout = layout,
            positions = NoPositions,
            shortcuts = KeyShortcuts(),
            sources =
                PaneSources(
                    settings = {
                        DocumentSettings(FavouritePens.DEFAULT, gestures, null, folder.path, receiver = null)
                    },
                    tree = TreeSource({ emptyList() }, courses) { 0 },
                ),
            navigation = PaneNavigation(back = {}, home = {}),
        )
    }

    private fun writePdf(
        name: String,
        pages: Int,
    ) {
        val pdf = PdfDocument()
        repeat(pages) { pdf.finishPage(pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, it + 1).create())) }
        File(folder, name).outputStream().use(pdf::writeTo)
        pdf.close()
    }

    protected val testStroke =
        Stroke(
            StrokeId("s1"),
            PageId.ofPdfPage(0),
            Tool.PEN,
            PenColour.BLACK.argb,
            InkTool.Pen(PenColour.BLACK).widthPt,
            drawnAtMs = 1_760_000_000_000,
            points = listOf(StrokePoint(10f, 20f, 0.5f, 0), StrokePoint(11f, 22f, 0.75f, 9)),
        )

    protected companion object {
        const val FIRST = "first.pdf"
        const val SECOND = "second.pdf"
        const val THIRD = "third.pdf"
        const val LONG = "long.pdf"
        const val SETTLE_MS = 1_500L
        private const val SHOWN_BY_MS = 10_000L
        private const val POLL_MS = 100L
        val TOP = TabPosition(pageIndex = 0, zoom = 1f)
    }
}

internal class MemorySettings :
    SettingsSource,
    SettingsStore {
    private val values = mutableMapOf<String, String>()

    override fun read(key: String): String? = values[key]

    override fun write(
        key: String,
        value: String,
    ) {
        values[key] = value
    }
}

private object NoPositions : ReadingPositions {
    override fun load(documentPath: String): ReadingPosition? = null

    override fun save(
        documentPath: String,
        position: ReadingPosition,
    ) = Unit

    override fun delete(documentPath: String) = Unit
}
