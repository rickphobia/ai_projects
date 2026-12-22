@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.panes

import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.SystemClock
import android.test.InstrumentationTestCase
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import com.rickphobia.ricknotes.MainActivity
import com.rickphobia.ricknotes.core.ink.FavouritePens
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

// Runs on Android because a shared picture is only placed on pages that are laid out.
class SharedPictureTabTest : InstrumentationTestCase() {
    private lateinit var folder: File
    private lateinit var layout: LayoutSetting<*>
    private val shared = mutableStateOf<SharedImage?>(null)

    override fun setUp() {
        super.setUp()
        folder = File(instrumentation.targetContext.cacheDir, "shared-picture-${SystemClock.uptimeMillis()}")
        assertTrue(folder.mkdirs())
        listOf(FIRST, SECOND).forEach(::writePdf)
        layout = LayoutSetting(MemorySettings())
    }

    override fun tearDown() {
        folder.deleteRecursively()
        super.tearDown()
    }

    fun testItGoesToTheTabInViewNotTheOneOpenBefore() =
        onPanes {
            change { open(SECOND, TOP) }
            share()
            assertEquals("pictures in the first and second Document", 0 to 1, pictures())
        }

    fun testItGoesToTheTabInViewAfterSwitchingBackAndForth() =
        onPanes {
            change { open(SECOND, TOP) }
            change { select(0, 0) }
            change { select(0, 1) }
            share()
            assertEquals("pictures in the first and second Document", 0 to 1, pictures())
        }

    fun testItGoesToTheTabLeftWhenTheFirstWasClosed() =
        onPanes {
            change { open(SECOND, TOP) }
            change { close(0, 0) }
            share()
            assertEquals("pictures in the first and second Document", 0 to 1, pictures())
        }

    fun testItGoesToThePaneLastTouched() =
        onPanes {
            change { split().open(SECOND, TOP) }
            share()
            assertEquals("pictures in the first and second Document", 0 to 1, pictures())
            change { focus(0) }
            share()
            assertEquals("pictures in the first and second Document", 1 to 1, pictures())
        }

    fun testClosingAndReopeningItsTabDoesNotPlaceItAgain() =
        onPanes {
            share()
            assertEquals("pictures in the first and second Document", 1 to 0, pictures())
            change { open(SECOND, TOP) }
            change { close(0, 0) }
            change { open(FIRST, TOP) }
            assertEquals("pictures in the first and second Document", 1 to 0, pictures())
        }

    fun testSwitchingTabsAfterwardsPlacesNoSecondOne() =
        onPanes {
            share()
            change { open(SECOND, TOP) }
            change { split() }
            change { focus(0).select(0, 0) }
            assertEquals("pictures in the first and second Document", 1 to 0, pictures())
        }

    // The Document screen with [FIRST] open.
    private fun onPanes(test: () -> Unit) {
        val activity = launchActivity(instrumentation.targetContext.packageName, MainActivity::class.java, null)
        try {
            layout.change { open(FIRST, TOP) }
            val context = context()
            instrumentation.runOnMainSync { activity.setContent { PaneScreen(context, shared.value) } }
            SystemClock.sleep(SETTLE_MS)
            test()
        } finally {
            activity.finish()
            SystemClock.sleep(SETTLE_MS)
        }
    }

    private fun change(change: Layout.() -> Layout) {
        instrumentation.runOnMainSync { layout.change(change) }
        SystemClock.sleep(SETTLE_MS)
    }

    private fun share() {
        val image = File(folder, "shared.png")
        val bitmap = Bitmap.createBitmap(IMAGE_PX, IMAGE_PX, Bitmap.Config.ARGB_8888)
        image.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        instrumentation.runOnMainSync { shared.value = SharedImage(Uri.fromFile(image)) {} }
        SystemClock.sleep(SETTLE_MS)
    }

    // How many images were ever placed on each Document: a Picture taken off keeps its image.
    private fun pictures(): Pair<Int, Int> = placedOn(FIRST) to placedOn(SECOND)

    private fun placedOn(document: String): Int =
        folder
            .walk()
            .filter { it.isFile && it.extension == "png" && it.parentFile?.name?.startsWith(document) == true }
            .count()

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
                        DocumentSettings(FavouritePens.DEFAULT, FingerGestures(), null, folder.path, receiver = null)
                    },
                    tree = TreeSource({ emptyList() }, courses) { 0 },
                ),
            navigation = PaneNavigation(back = {}, home = {}),
        )
    }

    private fun writePdf(name: String) {
        val pdf = PdfDocument()
        pdf.finishPage(pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create()))
        File(folder, name).outputStream().use(pdf::writeTo)
        pdf.close()
    }

    private companion object {
        const val FIRST = "first.pdf"
        const val SECOND = "second.pdf"
        const val IMAGE_PX = 64
        const val SETTLE_MS = 1_500L
        val TOP = TabPosition(pageIndex = 0, zoom = 1f)
    }
}

private class MemorySettings :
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
