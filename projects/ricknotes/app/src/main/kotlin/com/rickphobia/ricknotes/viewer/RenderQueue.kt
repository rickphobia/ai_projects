package com.rickphobia.ricknotes.viewer

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executor
import java.util.concurrent.PriorityBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * One thread, named [threadName], for all of a Document's drawing. What is waiting for [pages] always
 * goes before what is waiting for [thumbnails], so a page on screen waits for one thumbnail at most.
 */
internal class RenderQueue(
    threadName: String,
) {
    private val executor =
        ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, PriorityBlockingQueue()) { Thread(it, threadName) }
    private val added = AtomicLong()

    val pages: CoroutineDispatcher = dispatcher(rank = 0)
    val thumbnails: CoroutineDispatcher = dispatcher(rank = 1)

    /** Runs [last] once the pages already waiting are done, then ends the thread. */
    fun close(last: () -> Unit) {
        executor.execute(Work(0, added.getAndIncrement(), last))
        executor.shutdown()
    }

    private fun dispatcher(rank: Int) =
        Executor { executor.execute(Work(rank, added.getAndIncrement(), it)) }.asCoroutineDispatcher()

    // The queue compares what it holds, and [number] keeps work of one rank in the order it came.
    private class Work(
        private val rank: Int,
        private val number: Long,
        private val work: Runnable,
    ) : Runnable by work,
        Comparable<Work> {
        override fun compareTo(other: Work) = compareValuesBy(this, other, Work::rank, Work::number)
    }
}
