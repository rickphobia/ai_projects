package com.rickphobia.ricknotes.ink

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.View
import java.lang.ref.PhantomReference
import java.lang.ref.ReferenceQueue

// Far longer than anything Jetpack Ink puts off for later on the UI thread, such as handing over finished strokes.
private const val STILL_ASKED_MS = 5_000L

/**
 * Ends the threads Jetpack Ink 1.0.0 leaves behind, one for every page. Ink throws if a thread that has ended is asked
 * to draw, so each ends only once its page has been garbage collected, and with it all that can write on the page, and
 * after [STILL_ASKED_MS] more for what Ink itself still had to do. For the UI thread only.
 */
internal class InkThreads {
    private val main = Handler(Looper.getMainLooper())
    private val collected = ReferenceQueue<View>()

    // Phantom references do their work only while something holds them. They don't hold the page.
    private val running = mutableSetOf<InkThread>()

    fun endWithIts(
        page: View,
        thread: HandlerThread,
    ) {
        running += InkThread(page, collected, thread)
    }

    fun endCollected() {
        while (true) {
            val gone = collected.poll() as InkThread? ?: return
            running -= gone
            main.postDelayed({ gone.thread.quitSafely() }, STILL_ASKED_MS)
        }
    }

    private class InkThread(
        page: View,
        queue: ReferenceQueue<View>,
        val thread: HandlerThread,
    ) : PhantomReference<View>(page, queue)
}
