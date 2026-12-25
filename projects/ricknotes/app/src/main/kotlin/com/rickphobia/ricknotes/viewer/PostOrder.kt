package com.rickphobia.ricknotes.viewer

import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/** Lets a Next, Stop, Rest or Back reach the receiver only after the Sends before it ended, well or badly. */
internal class PostOrder {
    private var sends: CompletableFuture<*> = CompletableFuture.completedFuture(Unit)

    @Synchronized
    fun send(
        threads: Executor,
        post: () -> Unit,
    ) {
        val ended = CompletableFuture<Unit>()
        sends = CompletableFuture.allOf(sends, ended)
        threads.execute {
            try {
                post()
            } finally {
                ended.complete(Unit)
            }
        }
    }

    /**
     * Posts after the Sends before it, as [afterSends], and a later one of either kind waits for it too. A later
     * [send] doesn't: the receiver takes any tap as the end of a break, so a Done may arrive before the Back.
     */
    @Synchronized
    fun inTurn(
        threads: Executor,
        post: () -> Unit,
    ) {
        val before = sends
        val ended = CompletableFuture<Unit>()
        sends = ended
        before.whenComplete { _, _ ->
            threads.execute {
                try {
                    post()
                } finally {
                    ended.complete(Unit)
                }
            }
        }
    }

    @Synchronized
    fun afterSends(
        threads: Executor,
        post: () -> Unit,
    ) {
        sends.whenComplete { _, _ -> threads.execute(post) }
    }
}
