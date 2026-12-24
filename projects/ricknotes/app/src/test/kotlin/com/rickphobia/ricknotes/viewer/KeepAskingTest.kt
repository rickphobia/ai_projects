package com.rickphobia.ricknotes.viewer

import com.rickphobia.ricknotes.core.scratch.NewItemsPoll
import com.rickphobia.ricknotes.core.scratch.ReceivedItems
import com.rickphobia.ricknotes.core.scratch.ReceiverAnswer
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class KeepAskingTest {
    @get:Rule val temp = TemporaryFolder()
    private val asked = CompletableDeferred<ReceiverAddress>()
    private val poll by lazy {
        val received = ReceivedItems(temp.newFolder("private").toPath(), temp.newFile("Week 1.pdf").toPath())
        val get = { address: ReceiverAddress, _: String, _: Long? ->
            asked.complete(address)
            ReceiverAnswer(200, """{"v":1,"next":0,"items":[]}""".encodeToByteArray())
        }
        NewItemsPoll("Week 1.pdf", received, get, {})
    }

    @Test
    fun `no address means no request, and it ends at once`() =
        runBlocking {
            withTimeout(WAIT_MS) { poll.keepAsking(null) }
            assertFalse(asked.isCompleted)
        }

    @Test
    fun `an address is asked`() =
        runBlocking {
            val address = checkNotNull(ReceiverAddress.parse("https://example.test"))
            val asking = launch { poll.keepAsking(address) }
            assertEquals(address, withTimeout(WAIT_MS) { asked.await() })
            asking.cancelAndJoin()
        }

    private companion object {
        const val WAIT_MS = 5_000L
    }
}
