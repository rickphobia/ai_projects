package com.rickphobia.ricknotes.viewer

import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/**
 * Orders receiver requests: a plain [send] goes at once unless an [ask] before it is still under way,
 * an [ask] waits for earlier [ask]s, and a Next, Stop, Rest or Back ([inTurn], [afterSends]) waits for
 * everything handed in before it, ended well or badly.
 */
internal class PostOrder {
    private var sends: CompletableFuture<*> = CompletableFuture.completedFuture(Unit)
    private var asks: CompletableFuture<*> = CompletableFuture.completedFuture(Unit)

    // CompletableFuture runs waiters last in, first out; chain hand-overs so queued Sends and Asks keep tap order.
    private var queued: CompletableFuture<*> = CompletableFuture.completedFuture(Unit)

    @Synchronized
    fun send(
        threads: Executor,
        post: () -> Unit,
    ) {
        sends = CompletableFuture.allOf(sends, afterQueued(threads, post))
    }

    /** Like [send], but every later [send] and [ask] waits until this one has ended, well or badly. */
    @Synchronized
    fun ask(
        threads: Executor,
        post: () -> Unit,
    ) {
        val ended = afterQueued(threads, post)
        asks = ended
        sends = CompletableFuture.allOf(sends, ended)
    }

    /**
     * Posts after the Sends and Asks before it, as [afterSends], and a later [inTurn] or [afterSends] waits
     * for it too. A later [send] or [ask] doesn't: the receiver takes any tap as the end of a break, so a
     * Done or Ask may arrive first.
     */
    @Synchronized
    fun inTurn(
        threads: Executor,
        post: () -> Unit,
    ) {
        sends = after(sends, threads, post)
    }

    @Synchronized
    fun afterSends(
        threads: Executor,
        post: () -> Unit,
    ) {
        sends.whenComplete { _, _ -> threads.execute(post) }
    }

    private fun afterQueued(
        threads: Executor,
        post: () -> Unit,
    ): CompletableFuture<Unit> {
        val before = CompletableFuture.allOf(queued, asks)
        val handed = CompletableFuture<Unit>()
        queued = handed
        return after(before, threads, post, handed)
    }

    private fun after(
        before: CompletableFuture<*>,
        threads: Executor,
        post: () -> Unit,
        handed: CompletableFuture<Unit>? = null,
    ): CompletableFuture<Unit> {
        val ended = CompletableFuture<Unit>()
        before.whenComplete { _, _ ->
            try {
                threads.execute {
                    try {
                        post()
                    } finally {
                        ended.complete(Unit)
                    }
                }
            } finally {
                handed?.complete(Unit)
            }
        }
        return ended
    }
}
