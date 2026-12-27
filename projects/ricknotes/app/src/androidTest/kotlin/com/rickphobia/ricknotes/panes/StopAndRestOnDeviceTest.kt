package com.rickphobia.ricknotes.panes

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.rickphobia.ricknotes.core.scratch.Rest
import com.rickphobia.ricknotes.rest.Bell
import com.rickphobia.ricknotes.rest.BreakTeller
import com.rickphobia.ricknotes.rest.Breaks
import com.rickphobia.ricknotes.start.StartTarget
import com.rickphobia.ricknotes.start.StartWish
import com.rickphobia.ricknotes.start.rememberBreakEnd
import com.rickphobia.ricknotes.viewer.StopState
import com.rickphobia.ricknotes.viewer.stopOf
import java.io.File
import java.util.concurrent.CompletableFuture

// Runs on Android because only a real screen is left, and only it shows the questions.
class StopAndRestOnDeviceTest : PaneScreenTestCase() {
    fun testLeavingTheAppSendsTheStopAtOnce() =
        onPanes {
            var sentAfterMs = -1L
            val tappedMs = SystemClock.uptimeMillis()
            instrumentation.runOnMainSync {
                stopOf(path).tap { sentAfterMs = SystemClock.uptimeMillis() - tappedMs }
                activity.moveTaskToBack(true)
            }
            // Longer than Undo, so a Stop that only its timer sends is seen too.
            SystemClock.sleep(StopState.UNDO_MS + SETTLE_MS)
            assertTrue("sent after $sentAfterMs ms", sentAfterMs in 0 until StopState.UNDO_MS)
        }

    fun testNextInABreakAsksFirst() =
        onPanes {
            val breaks = Breaks.of(instrumentation.targetContext)
            tap("Scratch pad")
            instrumentation.runOnMainSync { breaks.begin(FIRST, path, MINUTES) }
            try {
                tap("Next")
                tap("Keep resting")
                assertTrue("still resting", breaks.isRunning)
                assertTrue("nothing went out", nexts().isEmpty())
                tap("Next")
                tap("End it and go on")
                assertNull(breaks.rest)
                assertEquals(1, nexts().size)
            } finally {
                instrumentation.runOnMainSync { breaks.end() }
            }
        }

    fun testAStartInABreakAsksFirstAndWaitsForTheBack() =
        onPanes {
            val breaks = Breaks(MemorySettings(), SilentBell, teller, log = {})
            val started = mutableListOf<CompletableFuture<*>>()
            val target = StartTarget(wanted = "y1s1/$FIRST", named = FIRST)
            val targets = mutableListOf<StartTarget>()
            instrumentation.runOnMainSync {
                activity.setContent {
                    val start =
                        rememberBreakEnd(breaks) { _, seen, told ->
                            targets.add(seen)
                            started.add(told)
                        }
                    TextButton({ start(StartWish("y1s1"), target) }) { Text("Teach me") }
                }
                breaks.begin(FIRST, path, MINUTES)
            }
            tap("Teach me")
            tap("Keep resting")
            assertTrue("no Start, still resting", started.isEmpty() && breaks.isRunning)
            tap("Teach me")
            tap("End it and go on")
            assertNull(breaks.rest)
            assertFalse("the study chat hasn't heard of the Back", started.single().isDone)
            backTold.complete(Unit)
            assertTrue(started.single().isDone)
            tap("Teach me")
            assertEquals("no break, no question", 2, started.size)
            assertTrue(started.last().isDone)
            assertEquals(listOf(target, target), targets)
        }

    private val path get() = File(folder, FIRST).path
    private val backTold = CompletableFuture<Unit>()
    private val teller =
        object : BreakTeller {
            override fun can(kind: String) = true

            override fun began(rest: Rest) = Unit

            override fun back(
                rest: Rest,
                nowMs: Long,
            ) = backTold
        }

    private fun nexts() = File("$path.scratch/sent").list().orEmpty().filter { it.startsWith("next-") }

    private fun tap(label: String) {
        assertTrue(label, button(label).performAction(AccessibilityNodeInfo.ACTION_CLICK))
        SystemClock.sleep(SETTLE_MS)
    }

    private object SilentBell : Bell {
        override fun set(rest: Rest) = Unit

        override fun ring(rest: Rest) = Unit

        override fun show(rest: Rest) = Unit

        override fun cancel() = Unit
    }

    private companion object {
        const val MINUTES = 25
    }
}
