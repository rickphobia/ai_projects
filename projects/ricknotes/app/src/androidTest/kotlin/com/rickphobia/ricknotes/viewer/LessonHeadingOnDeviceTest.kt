package com.rickphobia.ricknotes.viewer

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import com.rickphobia.ricknotes.panes.PaneScreenTestCase
import java.io.File

class LessonHeadingOnDeviceTest : PaneScreenTestCase() {
    fun testLessonHeadingShowsBothPartCounts() {
        val lessons = File(folder, "$FIRST.scratch/lessons").apply { mkdirs() }
        File(lessons, "1000.md").writeText("With chapter.")
        File(lessons, "1000.json").writeText(
            """{"topic":{"number":"8.1","at":2,"of":6,"chapterAt":2,"chapterOf":11}}""",
        )
        onPanes {
            assertTrue(button("AI").performAction(AccessibilityNodeInfo.ACTION_CLICK))
            waitForTexts("Lesson · 8.1 · part 2 of 6 · Chapter 8: part 2 of 11", expected = 1)
        }
    }

    fun testLessonHeadingsShowValidTopicAndPlainFallback() {
        val lessons = File(folder, "$FIRST.scratch/lessons").apply { mkdirs() }
        File(lessons, "1000.md").writeText("With topic.")
        File(lessons, "1000.json").writeText("""{"topic":{"number":"7.1","at":1,"of":6}}""")
        File(lessons, "2000.md").writeText("Without topic.")
        File(lessons, "3000.md").writeText("Broken topic.")
        File(lessons, "3000.json").writeText("""{"topic":{"number":"bad!","at":9,"of":1}}""")
        onPanes {
            assertTrue(button("AI").performAction(AccessibilityNodeInfo.ACTION_CLICK))
            waitForTexts("Lesson · 7.1 · topic 1 of 6", expected = 1)
            assertEquals(1, texts("Lesson · 7.1 · topic 1 of 6").size)
            assertEquals(2, texts("Lesson").size)
        }
    }

    private fun waitForTexts(
        label: String,
        expected: Int,
    ) {
        val deadline = SystemClock.uptimeMillis() + WAIT_MS
        while (SystemClock.uptimeMillis() < deadline) {
            if (texts(label).size == expected) return
            SystemClock.sleep(POLL_MS)
        }
        throw AssertionError("expected $expected of '$label', saw ${texts(label).size}")
    }

    private fun texts(label: String): List<AccessibilityNodeInfo> =
        instrumentation.uiAutomation.rootInActiveWindow
            ?.let(::walk)
            .orEmpty()
            .filter { label == it.text?.toString() || label == it.contentDescription?.toString() }
            .toList()

    private fun walk(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> =
        sequenceOf(node) + (0 until node.childCount).asSequence().mapNotNull(node::getChild).flatMap(::walk)

    private companion object {
        const val WAIT_MS = 10_000L
        const val POLL_MS = 100L
    }
}
