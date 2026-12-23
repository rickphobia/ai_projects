package com.rickphobia.ricknotes.ink

import android.os.HandlerThread
import java.lang.ref.PhantomReference
import java.lang.ref.ReferenceQueue

/**
 * Ends the threads Jetpack Ink 1.0.0 leaves behind, one for every page. Ink throws if a thread that has ended is asked
 * to draw, so each ends only after its executor, the one thing that can ask it, has been garbage collected.
 * For the UI thread only.
 */
internal class InkThreads {
    private val collected = ReferenceQueue<Any>()

    // Phantom references do their work only while something holds them. They hold neither page nor executor.
    private val running = mutableSetOf<InkThread>()

    fun endWithIts(
        executor: Any,
        thread: HandlerThread,
    ) {
        running += InkThread(executor, collected, thread)
    }

    fun endCollected() {
        while (true) {
            val gone = collected.poll() as InkThread? ?: return
            gone.thread.quitSafely()
            running -= gone
        }
    }

    private class InkThread(
        executor: Any,
        queue: ReferenceQueue<Any>,
        val thread: HandlerThread,
    ) : PhantomReference<Any>(executor, queue)
}
