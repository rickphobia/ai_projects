package com.rickphobia.ricknotes.ink

import android.os.Handler
import android.os.HandlerThread
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.ink.authoring.InProgressStrokesView
import com.rickphobia.ricknotes.logging.AppLog
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

// The fixed end of its name; what comes before is a class name.
private const val INK_THREAD = "_Render"

// Three times the longest draw seen in 669 closes on an emulator without a graphics chip. Only a stuck graphics
// driver gets here, and then the app must not hang with it.
private const val LONGEST_DRAW_MS = 1_000L

private val threads = InkThreads()

/**
 * Sets up the low-latency renderer now rather than on the first stroke, so it isn't late, and makes it safe to close.
 *
 * Jetpack Ink 1.0.0 draws on a thread of its own, but closes its buffers on the UI thread as soon as its surface goes
 * or changes size. Closing one while it is being drawn into crashes the app in Android's render thread. So Ink's
 * thread is held between two draws while the buffers close.
 *
 * It also never ends that thread, and keeps a page that closes while its buffers are still opening. So the thread is
 * ended for it, the page is cut loose from its ink view, and [InkBuffers] closes what is still open.
 * Decision 0014 says when all this can go.
 *
 * Call it once the view is in its page.
 */
internal fun InProgressStrokesView.initSafely() {
    val page = parent as ViewGroup
    page.letGoOf(this)
    threads.endCollected()
    val before = inkThreads()
    eagerInit()
    val thread = (inkThreads() - before).singleOrNull()
    if (thread == null) {
        AppLog.w("no Ink thread to hold: closing a page while writing may crash")
        return
    }
    threads.endWithIts(page, thread)
    val hold = InkThreadHold(thread)
    val buffers = InkBuffers.of(this, Handler(thread.looper))
    // Android calls a surface's callbacks in the order they were added, so one goes in before Ink's and one after.
    val beforeInk =
        OnSurfaceGone {
            hold.take()
            buffers?.beforeInk()
        }
    val afterInk =
        OnSurfaceGone {
            hold.release()
            buffers?.afterInk()
        }
    onChildAdded { shapes ->
        (shapes as ViewGroup).onChildAdded { child -> (child as? SurfaceView)?.holder?.addCallback(beforeInk) }
        shapes.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    val surface = (0 until shapes.childCount).firstNotNullOf { shapes.getChildAt(it) as? SurfaceView }
                    surface.holder.addCallback(afterInk)
                }

                override fun onViewDetachedFromWindow(v: View) = Unit
            },
        )
    }
}

/**
 * Takes [ink] out of this page while the page is in no window. Ink may keep the ink view for good, and through its
 * parent that would keep the page and all its strokes.
 */
private fun ViewGroup.letGoOf(ink: View) =
    addOnAttachStateChangeListener(
        object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (ink.parent == null) addView(ink)
            }

            override fun onViewDetachedFromWindow(v: View) = removeView(ink)
        },
    )

private fun inkThreads(): Set<HandlerThread> {
    val group = checkNotNull(Thread.currentThread().threadGroup)
    val threads = arrayOfNulls<Thread>(group.activeCount() * 2)
    group.enumerate(threads)
    return threads.filterIsInstance<HandlerThread>().filterTo(mutableSetOf()) { it.name.endsWith(INK_THREAD) }
}

private fun ViewGroup.onChildAdded(added: (View) -> Unit) =
    setOnHierarchyChangeListener(
        object : ViewGroup.OnHierarchyChangeListener {
            override fun onChildViewAdded(
                parent: View,
                child: View,
            ) = added(child)

            override fun onChildViewRemoved(
                parent: View,
                child: View,
            ) = Unit
        },
    )

/** Keeps the [thread] one Ink view draws on waiting between two draws. */
private class InkThreadHold(
    thread: HandlerThread,
) {
    private val inkThread = Handler(thread.looper)
    private var held: CountDownLatch? = null

    fun take() {
        val drawn = CountDownLatch(1)
        val closed = CountDownLatch(1)
        held = closed
        // In front, so it waits for the draw being made and not for the ones still queued.
        inkThread.postAtFrontOfQueue {
            drawn.countDown()
            closed.await()
        }
        if (!drawn.await(LONGEST_DRAW_MS, TimeUnit.MILLISECONDS)) {
            AppLog.w("closed an Ink page in the middle of a draw, after waiting $LONGEST_DRAW_MS ms")
        }
    }

    fun release() {
        held?.countDown()
        held = null
    }
}

private class OnSurfaceGone(
    private val run: () -> Unit,
) : SurfaceHolder.Callback {
    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(
        holder: SurfaceHolder,
        format: Int,
        width: Int,
        height: Int,
    ) = run()

    override fun surfaceDestroyed(holder: SurfaceHolder) = run()
}
