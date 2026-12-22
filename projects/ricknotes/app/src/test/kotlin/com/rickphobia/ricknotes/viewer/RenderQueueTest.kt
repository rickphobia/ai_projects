package com.rickphobia.ricknotes.viewer

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch

class RenderQueueTest {
    private val queue = RenderQueue("test")
    private val drawn = Collections.synchronizedList(mutableListOf<String>())
    private val busy = CountDownLatch(1)

    @Test
    fun `a page asked for last is drawn before the thumbnails waiting`() =
        runBlocking {
            val first = launch(queue.thumbnails) { busy.await() }
            val thumbnails = (1..3).map { launchNow { drawn.add("thumbnail $it") } }
            val page = launch(start = CoroutineStart.UNDISPATCHED) { onPages { drawn.add("page") } }
            busy.countDown()
            (thumbnails + first + page).joinAll()

            assertEquals(listOf("page", "thumbnail 1", "thumbnail 2", "thumbnail 3"), drawn)
        }

    @Test
    fun `flinging past 100 pages draws only the thumbnails still in view`() =
        runBlocking {
            val first = launch(queue.thumbnails) { busy.await() }
            val rows = (1..100).map { launchNow { drawn.add("$it") } }
            rows.take(95).forEach(Job::cancel)
            busy.countDown()
            (rows + first).joinAll()

            assertEquals((96..100).map(Int::toString), drawn)
        }

    @Test
    fun `closing waits for the pages asked for before it`() =
        runBlocking {
            val first = launch(queue.thumbnails) { busy.await() }
            val page = launch(start = CoroutineStart.UNDISPATCHED) { onPages { drawn.add("page") } }
            val closed = CountDownLatch(1)
            queue.close {
                drawn.add("closed")
                closed.countDown()
            }
            busy.countDown()
            listOf(first, page).joinAll()
            closed.await()

            assertEquals(listOf("page", "closed"), drawn)
        }

    private fun CoroutineScope.launchNow(draw: () -> Unit) =
        launch(start = CoroutineStart.UNDISPATCHED) { withContext(queue.thumbnails) { draw() } }

    private suspend fun onPages(draw: () -> Unit) = withContext(queue.pages) { draw() }
}
