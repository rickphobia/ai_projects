package com.rickphobia.ricknotes.viewer

import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

/** Lets a Next reach the receiver only after the Sends before it have ended, well or badly. */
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

    @Synchronized
    fun afterSends(
        threads: Executor,
        post: () -> Unit,
    ) {
        sends.whenComplete { _, _ -> threads.execute(post) }
    }
}
