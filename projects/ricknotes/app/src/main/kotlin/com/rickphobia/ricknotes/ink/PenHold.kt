package com.rickphobia.ricknotes.ink

import android.content.res.Resources
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import com.rickphobia.ricknotes.core.ink.ScreenPoint
import com.rickphobia.ricknotes.core.session.Clock
import com.rickphobia.ricknotes.logging.AppLog

// Android's own touch slop: a tap may move this far.
private const val SLOP_DP = 8f

/**
 * Keeps a stroke that lands before its page is there. A new page takes a few hundred ms to be laid out, and until
 * then the pen would write on the page being left, or on nothing.
 *
 * Every touch of the window comes through [dispatch] before Compose sees it; [HeldTouches] has the rules.
 */
internal object PenHold {
    /** An [event], and how to [send] it on. */
    private class Sent(
        val event: MotionEvent,
        val send: (MotionEvent) -> Boolean,
    )

    private val touches = HeldTouches(Player, MainThread, AppLog::i)

    // Lazy: tests without Android have no screen to ask.
    private val secondTap by lazy {
        SecondTap(Player, Spots, SLOP_DP * Resources.getSystem().displayMetrics.density)
    }

    /** Hands a touch, hover or wheel [event] to [send], now or once the page it is for is there. */
    fun dispatch(
        event: MotionEvent,
        send: (MotionEvent) -> Boolean,
    ): Boolean = secondTap.take(Sent(event, send), touches::take)

    /** A menu over a page has closed. */
    fun menuClosed() = secondTap.menuClosed(SystemClock.uptimeMillis())

    fun switched(
        place: PagePlace,
        number: Int,
    ) = touches.switched(place, number)

    /** Follows [view], just made, as page [number] of [place]. */
    fun follow(
        view: View,
        place: PagePlace,
        number: Int,
    ) {
        val page = HeldPage(number, view::areaInWindow)
        place.made = page
        view.addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
            if (right > left) touches.laidOut(place, page)
        }
        view.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit

                override fun onViewDetachedFromWindow(v: View) = touches.closed(place, page)
            },
        )
    }

    fun leave() = touches.leave()

    /** Whether a stroke waits for its page, in either Pane. Nothing that watches the pen has seen it yet. */
    val holdsStroke: Boolean get() = touches.holdsStroke

    private object Player : TouchPlayer<Sent> {
        override fun penDown(touch: Sent): ScreenPoint? {
            val event = touch.event
            val down =
                event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_POINTER_DOWN
            val index = event.actionIndex
            val tool = event.getToolType(index)
            val pen = tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER
            if (!down || !pen) return null
            return ScreenPoint(event.getX(index), event.getY(index))
        }

        override fun begins(touch: Sent) = touch.event.actionMasked == MotionEvent.ACTION_DOWN

        override fun ends(touch: Sent) =
            touch.event.actionMasked == MotionEvent.ACTION_UP || touch.event.actionMasked == MotionEvent.ACTION_CANCEL

        override fun inGesture(touch: Sent) =
            when (touch.event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_MOVE,
                MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL,
                -> true

                else -> false
            }

        // With the points Android batched into it.
        override fun copy(touch: Sent) = Sent(MotionEvent.obtain(touch.event), touch.send)

        override fun play(touch: Sent) = touch.send(touch.event)

        override fun cancel(touch: Sent) {
            val cancel = MotionEvent.obtain(touch.event).apply { action = MotionEvent.ACTION_CANCEL }
            touch.send(cancel)
            cancel.recycle()
        }

        override fun recycle(touch: Sent) = touch.event.recycle()
    }

    private object Spots : TouchSpots<Sent> {
        override fun timeMs(touch: Sent) = touch.event.eventTime

        override fun single(touch: Sent): ScreenPoint? {
            val event = touch.event
            if (event.pointerCount > 1 || event.actionMasked == MotionEvent.ACTION_CANCEL) return null
            return ScreenPoint(event.x, event.y)
        }
    }

    private object MainThread : ScreenTimes {
        private val main by lazy { Handler(Looper.getMainLooper()) }

        override fun soon(task: () -> Unit) {
            main.post(task)
        }

        // Compose may hear of a change only in the first frame, and then follows it in the second. Posted from inside
        // that one, so it runs once it is laid out.
        override fun afterFrame(task: () -> Unit) {
            val frames = Choreographer.getInstance()
            frames.postFrameCallback { frames.postFrameCallback { main.post(task) } }
        }

        override fun after(
            ms: Long,
            task: () -> Unit,
        ) {
            main.postDelayed(task, ms)
        }

        override fun nowMs() = SystemClock.uptimeMillis()
    }
}

/** [view], just made, is page [number] of this place: the pen's strokes wait for it. */
internal fun <V : View> PagePlace.follow(
    view: V,
    number: Int,
): V = view.also { PenHold.follow(it, this, number) }

/** The time of day at which [event] happened. A stroke may have waited for its page, so that isn't always now. */
internal fun Clock.timeOf(event: MotionEvent): Long = nowMs() - (SystemClock.uptimeMillis() - event.eventTime)

private fun View.areaInWindow(): WindowArea {
    val at = IntArray(2).also(::getLocationInWindow)
    return WindowArea(at[0].toFloat(), at[1].toFloat(), (at[0] + width).toFloat(), (at[1] + height).toFloat())
}
