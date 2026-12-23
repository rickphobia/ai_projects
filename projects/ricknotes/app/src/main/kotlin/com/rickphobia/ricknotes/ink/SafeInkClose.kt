package com.rickphobia.ricknotes.ink

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import androidx.ink.authoring.InProgressStrokesView
import com.rickphobia.ricknotes.logging.AppLog
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

// Three times the longest draw seen in 669 closes on an emulator without a graphics chip. Only a stuck graphics
// driver gets here, and then the app must not hang with it.
private const val LONGEST_DRAW_MS = 1_000L

private val inkThreads = InkThreads()

/** Hears of every touch from the app's window, and of every new page here. */
internal val inkClosingMoment = ClosingMoment(SystemClock::uptimeMillis)

/**
 * Sets up the low-latency renderer now rather than on the first stroke, so it isn't late, and makes it safe to close.
 *
 * Jetpack Ink 1.0.0 gets closing wrong in three ways, all put right here (decision 0014 says when this can go):
 * - It closes its buffers on the UI thread while its own thread may be drawing into them, which crashes the app.
 * - It forgets a buffer if it is closed while still opening, which keeps the whole page in memory.
 * - It never ends its thread.
 */
internal fun InProgressStrokesView.initSafely() {
    inkThreads.endCollected()
    eagerInit()
    val internals =
        try {
            InkInternals(this)
        } catch (e: ReflectiveOperationException) {
            AppLog.e("Jetpack Ink isn't built as expected: closing a page may crash or leave it in memory", e)
            return
        }
    inkThreads.endWithIts(internals.threadExecutor, internals.thread)
    val listener = SafeSurfaceListener(internals)
    // Ink adds its own listener each time the view comes into a window, just before this is called.
    internals.shapes.addOnAttachStateChangeListener(
        object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                val shapes = internals.shapes
                val surface = (0 until shapes.childCount).firstNotNullOf { shapes.getChildAt(it) as? SurfaceView }
                surface.holder.removeCallback(internals.surfaceListener)
                surface.holder.addCallback(listener)
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        },
    )
}

/** Stands in for Ink's own listener: Ink hears the same, once it is open and while its thread waits. */
private class SafeSurfaceListener(
    private val internals: InkInternals,
) : SurfaceHolder.Callback {
    private val main = Handler(Looper.getMainLooper())
    private val hold = InkThreadHold(internals.thread)
    private val gate =
        OpeningGate(
            isOpening = internals::isOpening,
            isGoodMoment = inkClosingMoment::isNow,
            clockMs = SystemClock::uptimeMillis,
            later = { delayMs, task -> main.postDelayed(task, delayMs) },
        )

    // Ink does nothing with this one, so it can't come too early for a close still waiting.
    override fun surfaceCreated(holder: SurfaceHolder) {
        val drawn = inkClosingMoment.pageCame()
        internals.shapes.viewTreeObserver.registerFrameCommitCallback(drawn)
    }

    override fun surfaceChanged(
        holder: SurfaceHolder,
        format: Int,
        width: Int,
        height: Int,
    ) = gate.resize {
        hold.during { internals.surfaceListener.surfaceChanged(holder, format, width, height) }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) =
        gate.close { hold.during { internals.surfaceListener.surfaceDestroyed(holder) } }
}

/** Keeps the [thread] one Ink view draws on waiting between two draws. */
private class InkThreadHold(
    thread: HandlerThread,
) {
    private val inkThread = Handler(thread.looper)

    fun during(close: () -> Unit) {
        val drawn = CountDownLatch(1)
        val closed = CountDownLatch(1)
        // In front, so it waits for the draw being made and not for the ones still queued.
        inkThread.postAtFrontOfQueue {
            drawn.countDown()
            closed.await()
        }
        if (!drawn.await(LONGEST_DRAW_MS, TimeUnit.MILLISECONDS)) {
            AppLog.w("closed an Ink page in the middle of a draw, after waiting $LONGEST_DRAW_MS ms")
        }
        try {
            close()
        } finally {
            closed.countDown()
        }
    }
}
