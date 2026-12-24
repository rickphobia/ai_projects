@file:Suppress("DEPRECATION")

package com.rickphobia.ricknotes.viewer

import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import com.rickphobia.ricknotes.MainActivity
import com.rickphobia.ricknotes.core.scratch.AwaitedAnswers
import com.rickphobia.ricknotes.core.scratch.ReceivedItems
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.scratch.ScratchStore
import com.rickphobia.ricknotes.ink.SaveThread
import java.io.File
import java.nio.file.Files

// Runs on Android because only a real window can tap the buttons and their menu.
class ScratchSendButtonsTest : InstrumentationTestCase() {
    fun testDoneAsksForConfidenceAndADoubleTapSendsOnce() {
        val context = instrumentation.targetContext
        val folder = Files.createTempDirectory(context.cacheDir.toPath(), "scratch").toFile()
        val activity = launchActivity(context.packageName, MainActivity::class.java, null)
        try {
            val pdf = File(folder, "Week 3.pdf").apply { writeText("a Document") }
            val pad = ScratchPad.open(pdf.toPath(), SaveThread)
            val id = pad.newQuestion()
            val received = ReceivedItems(File(folder, "private").toPath(), pdf.toPath())
            val waiting = WaitingState(AwaitedAnswers(pdf.toPath(), received, System::currentTimeMillis))
            val sender = QuestionSender.of(pdf.name, null, waiting, tapped = {}, picture = { null })
            instrumentation.runOnMainSync {
                activity.setContent { Row(Modifier.safeDrawingPadding()) { ScratchSendButtons(pad, id, sender) } }
            }
            val sent = File(folder, "Week 3.pdf.scratch/sent")
            find("Done").click()
            find("Fairly sure 75%")
            assertFalse("Done sends nothing before the pick", sent.exists())
            find("Fairly sure 75%").click()
            waitFor("one marker") { sent.list()?.singleOrNull { it.endsWith(".json") && !it.startsWith(".") } }
            val stuck = find("Stuck")
            stuck.click()
            stuck.click()
            waitFor("the Stuck marker") { sent.list()?.takeIf { it.size == 2 } }
            SystemClock.sleep(SETTLE_MS)
            val times = checkNotNull(sent.list()).map { it.substringAfter('-').removeSuffix(".json").toLong() }.sorted()
            val store = ScratchStore(pdf.toPath())
            assertEquals(
                listOf(ScratchSend.FAIRLY_SURE, ScratchSend.STUCK),
                times.map { store.sentChoice(id, it) },
            )
        } finally {
            activity.finish()
            folder.deleteRecursively()
        }
    }

    private fun find(text: String): AccessibilityNodeInfo =
        waitFor(text) {
            instrumentation.uiAutomation.rootInActiveWindow
                ?.let(::nodes)
                ?.firstOrNull { it.text?.toString() == text }
        }

    // Compose doesn't answer Android's own search by text.
    private fun nodes(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> =
        sequenceOf(node) + (0 until node.childCount).asSequence().mapNotNull(node::getChild).flatMap(::nodes)

    private fun AccessibilityNodeInfo.click() {
        val button = generateSequence(this) { it.parent }.first { it.isClickable }
        assertTrue(button.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }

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
        const val WAIT_MS = 10_000L
        const val POLL_MS = 50L
        const val SETTLE_MS = 500L
    }
}
