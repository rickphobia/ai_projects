package com.rickphobia.ricknotes.core.session

import com.rickphobia.ricknotes.core.ink.InkTool
import com.rickphobia.ricknotes.core.ink.PageId
import com.rickphobia.ricknotes.core.ink.PenColour
import com.rickphobia.ricknotes.core.ink.Stroke
import com.rickphobia.ricknotes.core.ink.StrokeId
import com.rickphobia.ricknotes.core.ink.StrokePoint
import com.rickphobia.ricknotes.core.ink.Tool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

class SharedSessionsTest {
    @get:Rule val folder = TemporaryFolder()

    private val clock = FakeClock()
    private val closed = mutableListOf<Boolean>()

    // Runs each save at once, as if the save thread were idle.
    private val sessions = SharedSessions<DocumentSession>({ it }, { save -> save() })
    private var opened = 0

    private val pdf: Path by lazy {
        folder.root
            .toPath()
            .resolve("Week 1.pdf")
            .also { Files.write(it, byteArrayOf(1, 2, 3)) }
    }

    private fun openTab(): DocumentSession =
        sessions.open(pdf) {
            opened++
            DocumentSession.open(pdf, 3, clock, object : SaveListener {})
        }

    private fun closeTab() = sessions.close(pdf) { saved -> closed.add(saved) }

    private val stroke =
        Stroke(
            StrokeId("s1"),
            PageId.ofPdfPage(0),
            Tool.PEN,
            PenColour.BLACK.argb,
            InkTool.Pen(PenColour.BLACK).widthPt,
            drawnAtMs = 1_760_000_000_000,
            points = listOf(StrokePoint(10f, 20f, 0.5f, 0), StrokePoint(11f, 22f, 0.75f, 9)),
        )

    @Test
    fun `two Tabs of one Document share one session`() {
        val first = openTab()
        val second = openTab()

        assertSame(first, second)
        assertEquals(1, opened)
    }

    @Test
    fun `closing one of two Tabs keeps the session and its undo history`() {
        val session = openTab()
        openTab()
        session.addStroke(stroke)

        closeTab()

        assertTrue(sessions.isOpen(pdf))
        assertSame(session, openTab())
        assertTrue(session.canUndo)
    }

    @Test
    fun `held finds an open session without counting a Tab, and nothing once it ends`() {
        assertEquals(null, sessions.held(pdf))
        val session = openTab()

        assertSame(session, sessions.held(pdf))
        closeTab()

        assertFalse(sessions.isOpen(pdf))
        assertEquals(null, sessions.held(pdf))
    }

    @Test
    fun `closing the last Tab saves the ink and ends the session`() {
        openTab().addStroke(stroke)

        closeTab()

        assertTrue(Files.exists(pdf.resolveSibling("Week 1.pdf.ink.json")))
        assertFalse(sessions.isOpen(pdf))
        assertEquals(listOf(true), closed)
        assertFalse(openTab().canUndo)
        assertEquals(2, opened)
    }

    @Test
    fun `a session whose last save failed is kept, so reopening gets every stroke back`() {
        openTab().addStroke(stroke)
        // A folder where the Ink file should be makes the save fail.
        Files.createDirectory(pdf.resolveSibling("Week 1.pdf.ink.json"))

        closeTab()

        assertEquals(listOf(false), closed)
        assertTrue(sessions.isOpen(pdf))
        assertTrue(openTab().canUndo)
    }

    @Test
    fun `a session whose last close failed to save is no longer open once a retry saves it`() {
        val session = openTab()
        session.addStroke(stroke)
        val inkFile = pdf.resolveSibling("Week 1.pdf.ink.json")
        // A folder where the Ink file should be makes the save fail.
        Files.createDirectory(inkFile)
        closeTab()
        assertEquals(listOf(false), closed)
        assertTrue(sessions.isOpen(pdf))

        // The disk is fixed and the retry saves the ink, with no Tab open.
        Files.delete(inkFile)
        clock.advance(DocumentSession.RETRY_DELAY_MS)
        assertEquals(SaveStatus.SAVED, session.status)

        // So Rename and Move are no longer refused as "still being saved".
        assertFalse(sessions.isOpen(pdf))
    }

    @Test
    fun `a Tab handed over keeps its session and undo history until it leaves its new place`() {
        val session = openTab()
        session.addStroke(stroke)

        assertTrue(sessions.handOver(pdf))
        closeTab()
        assertTrue(sessions.isOpen(pdf))
        assertSame(session, openTab())
        assertTrue(session.canUndo)

        // The new place's Tab closes, and with it what kept the session for it.
        closeTab()
        closeTab()
        assertFalse(sessions.isOpen(pdf))
    }

    @Test
    fun `a Tab handed over and closed before it opened leaves nothing open, with its ink saved`() {
        openTab().addStroke(stroke)

        sessions.handOver(pdf)
        closeTab()
        closeTab()

        assertFalse(sessions.isOpen(pdf))
        assertEquals(listOf(true), closed)
        assertEquals(listOf(stroke), openTab().strokes)
    }

    @Test
    fun `handing over a Document that isn't open does nothing`() {
        assertFalse(sessions.handOver(pdf))

        assertFalse(sessions.isOpen(pdf))
        openTab()
        closeTab()
        assertFalse(sessions.isOpen(pdf))
    }

    @Test
    fun `a session held for a change ends once both the Tab and the change are done`() {
        val session = openTab()

        sessions.hold(pdf)
        closeTab()
        assertSame(session, sessions.held(pdf))

        session.addStroke(stroke)
        closeTab()
        assertFalse(sessions.isOpen(pdf))
        assertEquals(listOf(true), closed)
    }

    @Test
    fun `closing a Document that isn't open is a bug`() {
        assertThrows(IllegalStateException::class.java) { closeTab() }
    }
}
