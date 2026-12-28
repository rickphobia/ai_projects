package com.rickphobia.ricknotes.viewer

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.Window
import androidx.core.graphics.createBitmap
import com.rickphobia.ricknotes.logging.AppLog

/**
 * Hides whatever [setHidden] hides, waits until a frame without it is drawn on [view], copies [area]
 * of [window] with [PixelCopy], and always puts it back through [setHidden] before calling [done] on
 * the main thread with the copied bitmap (or null on failure).
 */
internal fun copyWindowWithoutLoop(
    window: Window,
    view: View,
    area: Rect,
    setHidden: (Boolean) -> Unit,
    done: (Bitmap?) -> Unit,
) {
    if (area.width() <= 0 || area.height() <= 0) {
        done(null)
        return
    }
    setHidden(true)
    afterDrawnFrame(view) {
        val bitmap = allocateCopy(area.width(), area.height())
        if (bitmap == null) {
            setHidden(false)
            done(null)
        } else {
            requestCopy(window, area, bitmap, setHidden, done)
        }
    }
}

private fun allocateCopy(
    width: Int,
    height: Int,
): Bitmap? =
    try {
        createBitmap(width, height)
    } catch (_: IllegalArgumentException) {
        null
    }

private fun requestCopy(
    window: Window,
    area: Rect,
    bitmap: Bitmap,
    setHidden: (Boolean) -> Unit,
    done: (Bitmap?) -> Unit,
) {
    try {
        PixelCopy.request(
            window,
            area,
            bitmap,
            { result ->
                setHidden(false)
                if (result == PixelCopy.SUCCESS) {
                    done(bitmap)
                } else {
                    bitmap.recycle()
                    AppLog.w("PixelCopy of AI panel item failed with code $result")
                    done(null)
                }
            },
            Handler(Looper.getMainLooper()),
        )
    } catch (e: IllegalArgumentException) {
        setHidden(false)
        bitmap.recycle()
        AppLog.w("PixelCopy of AI panel item refused its area", e)
        done(null)
    }
}

private fun afterDrawnFrame(
    view: View,
    run: () -> Unit,
) {
    if (!view.viewTreeObserver.isAlive) {
        view.post(run)
        return
    }
    // Two animation ticks ensure Compose applies the hidden state before we wait for frame commit.
    view.postOnAnimation {
        view.postOnAnimation {
            val observer = view.viewTreeObserver
            if (!observer.isAlive) {
                view.post(run)
            } else {
                observer.registerFrameCommitCallback { view.post(run) }
                view.invalidate()
            }
        }
    }
}
