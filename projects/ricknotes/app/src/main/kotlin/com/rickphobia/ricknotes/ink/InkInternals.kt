package com.rickphobia.ricknotes.ink

import android.os.HandlerThread
import android.view.SurfaceHolder
import android.view.ViewGroup
import androidx.ink.authoring.InProgressStrokesView
import java.util.concurrent.atomic.AtomicReference

/**
 * The private parts of Jetpack Ink 1.0.0 that closing a page safely needs, for a view that is set up. Reading them
 * throws [ReflectiveOperationException] with an Ink that is built differently; `InkVersionTest` stops an update first.
 */
internal class InkInternals(
    view: InProgressStrokesView,
) {
    /** The view that holds Ink's surface while it is in a window. */
    val shapes = view.privateField("inProgressShapesView") as ViewGroup

    private val helper = shapes.privateField("initializedState").privateField("renderHelper")

    /** What Ink itself listens to its surface with. */
    val surfaceListener = helper.privateField("surfaceListener") as SurfaceHolder.Callback

    /** All of Ink's work for its [thread] goes through this, so nothing can ask the thread for more once it is gone. */
    val threadExecutor = helper.privateField("renderThreadExecutor")

    val thread = threadExecutor.privateField("thread") as HandlerThread

    /** Whether Ink has begun to open its buffers and doesn't have both yet. */
    val isOpening: Boolean
        get() {
            val viewport = helper.privateFieldOrNull("currentViewport") ?: return false
            val buffers = viewport.privateField("buffersState").privateField("stateInternal") as AtomicReference<*>
            return buffers.get() == null
        }
}

private fun Any.privateField(name: String): Any =
    privateFieldOrNull(name) ?: throw NoSuchFieldException("${javaClass.name}.$name is null")

private fun Any.privateFieldOrNull(name: String): Any? {
    val field = javaClass.getDeclaredField(name)
    field.isAccessible = true
    return field.get(this)
}
