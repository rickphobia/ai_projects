@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.viewer

import android.graphics.Rect
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.MainActivity
import com.rickphobia.ricknotes.core.scratch.Awaited
import com.rickphobia.ricknotes.core.scratch.SendWay
import java.io.File
import java.nio.file.Files

// Runs on Android because only a real window lays the row out.
class WritingRowTest : InstrumentationTestCase() {
    fun testNothingMovesWhenALineComesOrGoes() {
        val context = instrumentation.targetContext
        val folder = Files.createTempDirectory(context.cacheDir.toPath(), "waiting").toFile()
        val activity = launchActivity(context.packageName, MainActivity::class.java, null)
        try {
            for (width in listOf(WIDE, NARROW)) {
                val pdf = File(folder, "Week $width.pdf")
                val state = waitingBeside(pdf) { NOW }
                val pen = PenNearby()
                instrumentation.runOnMainSync {
                    activity.setContent {
                        Column(Modifier.safeDrawingPadding().width(width.dp)) {
                            Box(Modifier.weight(1f), Alignment.BottomStart) { Text("end of page $width") }
                            WritingRow(state, pen, { TextButton({}) { Text("Next") } }) {
                                listOf("Done", "Stuck", "Ask").forEach { TextButton({}) { Text(it) } }
                            }
                        }
                    }
                }
                find("end of page $width")
                val before = places(width)
                // As after a tap with the pen: it is still down on the page's side of the row.
                pen.seen(isDown = true)
                state.tapped(Awaited("done", NOW, 1, null, SendWay.SAVED))
                val line = find("Q1 saved · it goes with the folder sync")
                assertEquals("$width dp", before, places(width))
                val (next, words) = place(find("Next")) to place(line)
                assertEquals("$width dp: between the buttons only when wide", width == WIDE, words.bottom > next.top)
                assertTrue(words.left >= 0 && (width == NARROW || words.right <= next.left))
                state.hide(checkNotNull(state.line).tap)
                waitFor("no line") { true.takeIf { state.line == null } }
                instrumentation.waitForIdleSync()
                assertEquals("$width dp, gone again", before, places(width))
            }
        } finally {
            activity.finish()
            folder.deleteRecursively()
        }
    }

    fun testTheButtonsAreAboveTheStripOfAndroidsOwnSwipe() {
        val context = instrumentation.targetContext
        val folder = Files.createTempDirectory(context.cacheDir.toPath(), "strip").toFile()
        val activity = launchActivity(context.packageName, MainActivity::class.java, null)
        try {
            instrumentation.runOnMainSync {
                activity.setContent {
                    Column {
                        Box(Modifier.weight(1f))
                        WritingRow(waitingBeside(File(folder, "Week.pdf")) { NOW }, PenNearby(), { Text("Next") }) {
                            Text("Done")
                        }
                    }
                }
            }
            val window = activity.window.decorView
            val strip = checkNotNull(window.rootWindowInsets).getInsets(WindowInsets.Type.navigationBars()).bottom
            assertTrue("this tablet has a strip", strip > 0)
            for (button in listOf("Done", "Next")) {
                val bottom = place(find(button)).bottom
                assertTrue("$button ends at $bottom", bottom <= window.height - strip)
            }
        } finally {
            activity.finish()
            folder.deleteRecursively()
        }
    }

    private fun places(width: Int) =
        listOf("end of page $width", "Done", "Stuck", "Ask", "Next").associateWith { place(find(it)) }

    private fun place(node: AccessibilityNodeInfo) = Rect().also(node::getBoundsInScreen)

    private fun find(text: String): AccessibilityNodeInfo =
        waitFor(text) {
            instrumentation.uiAutomation.rootInActiveWindow
                ?.let(::nodes)
                ?.firstOrNull { it.text?.toString() == text }
        }

    // Compose doesn't answer Android's own search by text.
    private fun nodes(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> =
        sequenceOf(node) + (0 until node.childCount).asSequence().mapNotNull(node::getChild).flatMap(::nodes)

    private fun <T : Any> waitFor(
        what: String,
        look: () -> T?,
    ): T {
        val deadline = SystemClock.uptimeMillis() + WAIT_MS
        while (SystemClock.uptimeMillis() < deadline) {
            look()?.let { return it }
            SystemClock.sleep(POLL_MS)
        }
        throw AssertionError("never saw $what")
    }

    private companion object {
        const val NOW = 1_766_400_000_000
        const val WIDE = 640
        const val NARROW = 400
        const val WAIT_MS = 10_000L
        const val POLL_MS = 50L
    }
}
