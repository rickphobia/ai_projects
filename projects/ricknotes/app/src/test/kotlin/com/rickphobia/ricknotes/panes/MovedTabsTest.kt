package com.rickphobia.ricknotes.panes

import com.rickphobia.ricknotes.core.layout.Layout
import com.rickphobia.ricknotes.core.layout.TabPosition
import com.rickphobia.ricknotes.core.layout.checkMissing
import com.rickphobia.ricknotes.core.layout.moveToOtherPane
import com.rickphobia.ricknotes.ink.DocumentInk
import com.rickphobia.ricknotes.ink.InkSessions
import com.rickphobia.ricknotes.ink.SaveThread
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class MovedTabsTest {
    @get:Rule val folder = TemporaryFolder()

    private val moved = MovedTabs()
    private val pdf by lazy { folder.newFile(NOTES) }

    // [NOTES] in the first Pane, another Document in the second.
    private val before =
        Layout()
            .open(NOTES, TOP)
            .split()
            .open("other.pdf", TOP)
            .close(1, 0)
    private val after = before.moveToOtherPane(0, 0)
    private val closed = after.close(0, 1)

    // The second Pane, now the first, with [NOTES] back in the other place.
    private val back =
        Layout(firstPlace = 1)
            .copy(panes = after.close(0, 1).panes)
            .split()
            .open(NOTES, TOP)
            .close(1, 0)

    private fun move() {
        moved.keepFor(1, NOTES, pdf)
        InkSessions.close(pdf)
        moved.keepOpenTabs(after)
    }

    @Test
    fun `a moved Tab closed before its Document opened leaves no session`() {
        DocumentInk.open(pdf, 1)
        move()
        assertTrue("open while moving", isOpen())

        moved.keepOpenTabs(closed)

        assertFalse("a session left behind", isOpen())
    }

    @Test
    fun `a moved Tab that opened keeps its session until it closes`() {
        DocumentInk.open(pdf, 1)
        val session = InkSessions.session(pdf)
        move()
        DocumentInk.open(pdf, 1)
        moved.keepOpenTabs(after)
        assertSame(session, InkSessions.session(pdf))

        InkSessions.close(pdf)
        moved.keepOpenTabs(closed)

        assertFalse("a session left behind", isOpen())
    }

    @Test
    fun `a Tab moved there and straight back keeps its session, and lets it go when it closes`() {
        DocumentInk.open(pdf, 1)
        val session = InkSessions.session(pdf)
        move()
        moved.keepFor(0, NOTES, pdf)
        moved.keepOpenTabs(back)
        DocumentInk.open(pdf, 1)
        assertSame(session, InkSessions.session(pdf))

        InkSessions.close(pdf)
        moved.keepOpenTabs(back.close(1, 0))

        assertFalse("a session left behind", isOpen())
    }

    @Test
    fun `closing the moved Tab leaves the session to another Tab of the same Document`() {
        DocumentInk.open(pdf, 1)
        DocumentInk.open(pdf, 1)
        move()

        moved.keepOpenTabs(closed)
        assertTrue("the other Tab's session", isOpen())

        InkSessions.close(pdf)
        assertFalse("a session left behind", isOpen())
    }

    @Test
    fun `a moved Tab whose Document goes missing, or whose screen goes, leaves no session`() {
        DocumentInk.open(pdf, 1)
        move()
        moved.keepOpenTabs(after.checkMissing { false })
        assertFalse("missing", isOpen())

        DocumentInk.open(pdf, 1)
        move()
        moved.letGoAll()
        assertFalse("screen gone", isOpen())
    }

    private fun isOpen(): Boolean {
        val saved = CountDownLatch(1)
        SaveThread.run(saved::countDown)
        assertTrue(saved.await(5, TimeUnit.SECONDS))
        return InkSessions.isOpen(pdf)
    }

    private companion object {
        const val NOTES = "notes.pdf"
        val TOP = TabPosition(0, 1f)
    }
}
