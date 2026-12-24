package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.scratch.Awaited
import com.rickphobia.ricknotes.core.scratch.Delivery
import com.rickphobia.ricknotes.core.scratch.SendWay
import com.rickphobia.ricknotes.core.scratch.Waiting
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WaitingStateTest {
    @get:Rule val temp = TemporaryFolder()
    private val pdf by lazy { temp.newFile("Week 1.pdf") }

    private fun tap(
        kind: String,
        timestamp: Long,
        questionId: Int?,
    ) = Awaited(kind, timestamp, questionId, null, SendWay.SENDING)

    @Test
    fun `both Panes show one line, with a tap in each, and each answer ends its own`() =
        runBlocking {
            // As waitingOf gives both the same one.
            val line = waitingFor(pdf, temp.newFolder("private")) { 5L }
            val (left, right) = tap("done", 1, 1) to tap("next", 2, null)
            line.tapped(left)
            line.tapped(right)
            line.went(right.key, Delivery.DELIVERED)
            assertEquals(right.key to 1, line.line?.run { tap to more })
            assertEquals(Waiting.SENT, line.says)
            val replies = temp.newFolder("Week 1.pdf.scratch", "replies")
            File(replies, "1-1.md").writeText("Right.")
            // Both look, one after the other.
            repeat(2) { line.look() }
            assertEquals(right.key to 0, line.line?.run { tap to more })
            File(replies.resolveSibling("lessons").apply { mkdirs() }, "9.md").writeText("Z = R")
            repeat(2) { line.look() }
            assertNull(line.line)
        }

    @Test
    fun `after a restart it shows at the first look`() =
        runBlocking {
            val folder = temp.newFolder("private")
            waitingFor(pdf, folder) { 5L }.run {
                tapped(tap("done", 1, 1))
                went(tap("done", 1, 1).key, Delivery.NOT_DELIVERED)
            }
            val again = waitingFor(pdf, folder) { 6L }
            assertNull(again.line)
            again.look()
            assertEquals(Waiting.BY_SYNC, again.says)
        }
}
