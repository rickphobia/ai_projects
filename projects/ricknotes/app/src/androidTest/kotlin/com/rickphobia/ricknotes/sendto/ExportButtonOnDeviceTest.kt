package com.rickphobia.ricknotes.sendto

import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.panes.PaneScreenTestCase
import java.io.File

// Runs on Android because it taps the toolbar and catches the Share sheet intent from the real window.
class ExportButtonOnDeviceTest : PaneScreenTestCase() {
    fun testExportButtonSharesTheExportWithoutOpeningAMenu() =
        onPanes {
            val original = File(folder, FIRST)
            val originalBytes = original.readBytes()
            val exportRoot = File(instrumentation.targetContext.cacheDir, EXPORT_FOLDER)
            exportRoot.deleteRecursively()
            val session = waitForSession(original)
            instrumentation.runOnMainSync { session.addStroke(testStroke) }
            val monitor =
                Instrumentation.ActivityMonitor(
                    IntentFilter(Intent.ACTION_CHOOSER),
                    null,
                    true,
                )
            instrumentation.addMonitor(monitor)
            try {
                val exportButton = waitForEnabled(EXPORT_WITH_INK)
                assertTrue("clicked Export with ink", exportButton.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                waitForHit(monitor)
                assertEquals("the Share sheet opened once", 1, monitor.hits)

                // PaneScreenTestCase keeps original PDFs outside shared_files.xml, so only the Export can be shared.
                val exported = File(exportRoot, "0/$FIRST")
                assertTrue("the Export file exists", exported.isFile && exported.length() > 0)
                assertFalse("the Export differs from the original", exported.readBytes().contentEquals(originalBytes))
                assertTrue("the original file is unchanged", original.readBytes().contentEquals(originalBytes))
            } finally {
                instrumentation.removeMonitor(monitor)
                exportRoot.deleteRecursively()
            }
        }

    fun testSendToMenuHasSaveACopyAndNoExportWithInkRow() =
        onPanes {
            waitForSession(File(folder, FIRST))
            assertTrue("clicked Send to", button(SEND_TO).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            // DropdownMenu is its own active window, so find() looks inside the open menu only.
            assertTrue("Save a copy… is enabled", button(SAVE_COPY).isEnabled)
            assertNull("no Export with ink row in Send to menu", find(EXPORT_WITH_INK))
        }

    private fun waitForSession(pdf: File) = waitFor("no session of ${pdf.name}") { InkSessions.session(pdf) }

    private fun waitForEnabled(label: String): AccessibilityNodeInfo =
        waitFor("$label stayed disabled") { button(label).takeIf { it.isEnabled } }

    private fun waitForHit(monitor: Instrumentation.ActivityMonitor) {
        val deadline = SystemClock.uptimeMillis() + EXPORT_TIMEOUT_MS
        while (monitor.hits == 0 && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(POLL_MS)
        }
    }

    private fun <T : Any> waitFor(
        message: String,
        value: () -> T?,
    ): T {
        val deadline = SystemClock.uptimeMillis() + EXPORT_TIMEOUT_MS
        while (SystemClock.uptimeMillis() < deadline) {
            value()?.let { return it }
            SystemClock.sleep(POLL_MS)
        }
        throw AssertionError(message)
    }

    private companion object {
        const val EXPORT_FOLDER = "shared/export"
        const val EXPORT_WITH_INK = "Export with ink"
        const val SEND_TO = "Send to"
        const val SAVE_COPY = "Save a copy…"
        const val EXPORT_TIMEOUT_MS = 10_000L
        const val POLL_MS = 100L
    }
}
