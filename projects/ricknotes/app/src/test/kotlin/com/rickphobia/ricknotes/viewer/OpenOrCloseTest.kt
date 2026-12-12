package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.session.SaveStatus
import com.rickphobia.ricknotes.core.session.SavingSession
import com.rickphobia.ricknotes.core.session.SharedSessions
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class OpenOrCloseTest {
    private class SavedSession : SavingSession {
        override val status = SaveStatus.SAVED

        override fun saveNow() = Unit
    }

    // Runs each save at once, as if the save thread were idle.
    private val sessions = SharedSessions<SavedSession>({ it }, { save -> save() })
    private val pdf: Path = Paths.get("Week 1.pdf")

    private fun openTab(): SavedSession = sessions.open(pdf) { SavedSession() }

    private fun closeTab(session: SavedSession) {
        assertSame("closes the session it opened", sessions.held(pdf), session)
        sessions.close(pdf) { }
    }

    @Test
    fun `a Tab closed while its Document is still opening closes the session it opened`() {
        val opening = CountDownLatch(1)
        val mayFinish = CountDownLatch(1)
        var delivered: SavedSession? = null
        runBlocking {
            val tab =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    openOrClose(
                        Dispatchers.IO,
                        open = {
                            opening.countDown()
                            check(mayFinish.await(WAIT_S, TimeUnit.SECONDS)) { "the test never let the open finish" }
                            openTab()
                        },
                        deliver = { delivered = it },
                        close = ::closeTab,
                    )
                }
            assertTrue(opening.await(WAIT_S, TimeUnit.SECONDS))
            // The Tab closes before the open returns its result.
            tab.cancel()
            mayFinish.countDown()
            tab.join()
        }

        assertNull(delivered)
        assertFalse(sessions.isOpen(pdf))
    }

    @Test
    fun `a session delivered to its Tab is left for the Tab to close`() {
        var delivered: SavedSession? = null
        runBlocking {
            openOrClose(Dispatchers.IO, ::openTab, deliver = { delivered = it }, close = ::closeTab)
        }

        assertTrue(sessions.isOpen(pdf))
        // The Tab that received it closes it when it leaves.
        assertSame(sessions.held(pdf), delivered)
        closeTab(checkNotNull(delivered))
        assertFalse(sessions.isOpen(pdf))
    }

    @Test
    fun `a Tab closed before its open starts opens nothing and closes nothing`() {
        var opened = 0
        runBlocking {
            val tab =
                launch {
                    openOrClose(
                        Dispatchers.IO,
                        open = {
                            opened++
                            openTab()
                        },
                        deliver = { },
                        close = ::closeTab,
                    )
                }
            tab.cancel()
            tab.join()
        }

        assertEquals(0, opened)
        assertFalse(sessions.isOpen(pdf))
    }

    private companion object {
        const val WAIT_S = 5L
    }
}
