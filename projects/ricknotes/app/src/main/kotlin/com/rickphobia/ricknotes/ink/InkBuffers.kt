package com.rickphobia.ricknotes.ink

import android.os.Handler
import androidx.ink.authoring.InProgressStrokesView
import com.rickphobia.ricknotes.logging.AppLog
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/**
 * Closes the graphics buffers Jetpack Ink 1.0.0 forgets.
 *
 * Ink opens two buffers for a page, one after the other, and knows them only once it has both. When the page closes or
 * changes size before that, `Viewport.discard` closes neither, and Android keeps them for good. Every buffer is first
 * drawn by a task Ink's UI executor is given, so [executor] stands in for that one and notes whose task it is.
 *
 * It reads private parts of Ink by name. `InkVersionTest` stops an update that renames one, and `InkCloseTest` counts
 * the buffers left. A buffer left open costs memory and a crash costs the app, so on any error it logs and gives up.
 *
 * UI thread only, though Ink's executor is not: Ink's own thread and Android's render thread give it tasks too. Those
 * hold no renderer and go straight on. The tasks that do hold one come from `drawAsync`, which Ink calls with this
 * executor on the UI thread alone, and they run there. So only the UI thread touches the sets below.
 *
 * @param inkThread closes the buffers: that waits for Android's render thread, which the UI thread has no time for.
 */
internal class InkBuffers private constructor(
    private val helper: Any,
    private val inkThread: Handler,
) {
    private val renderers = mutableSetOf<Any>()
    private val forgotten = mutableSetOf<Any>()
    private var viewport: Any? = null
    private var before = emptySet<Any>()

    // Set on Ink's thread too, where the buffers close.
    @Volatile private var gaveUp = false

    /** Before Ink hears that its surface goes or changes. */
    fun beforeInk() =
        orGiveUp {
            renderers.removeAll { it.isClosed() }
            viewport = helper.read(VIEWPORT)
            before = renderers.toSet()
        }

    /** After Ink has: what it closed is closed, and what it opened is new. */
    fun afterInk() =
        orGiveUp {
            val left = viewport
            viewport = null
            if (left != null && helper.read(VIEWPORT) !== left) closeForgotten()
        }

    private fun closeForgotten() {
        for (renderer in before.filterNot { it.isClosed() }) {
            renderers -= renderer
            // Nothing draws into it while it closes. Ink's thread draws only into buffers Ink knows, and is the one
            // that closes. The UI thread leaves it alone from here on. And Android destroys it on its render thread,
            // after any draw going on there.
            forgotten += renderer
            // Asked again there: closing one twice would lower a count the graphics library shares between buffers.
            inkThread.post { orGiveUp { if (!renderer.isClosed()) renderer.close() } }
        }
    }

    // What a call by name throws, whatever it is, comes wrapped in a ReflectiveOperationException.
    private fun orGiveUp(work: () -> Unit) {
        if (gaveUp) return
        try {
            work()
        } catch (e: ReflectiveOperationException) {
            gaveUp = true
            AppLog.w("no longer closing the buffers Jetpack Ink forgets on this page", e)
        }
    }

    @Suppress("SpreadOperator") // The only way to pass a call on as it came.
    private fun executor(inks: Any): Any {
        val type = Class.forName(EXECUTOR, false, inks.javaClass.classLoader)
        return Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, arguments ->
            (arguments?.firstOrNull() as? Runnable)?.let { arguments[0] = watched(it) }
            method.isAccessible = true
            try {
                method.invoke(inks, *arguments.orEmpty())
            } catch (e: InvocationTargetException) {
                throw e.targetException
            }
        }
    }

    private fun watched(task: Runnable): Runnable {
        var drawn: Any? = null
        orGiveUp { drawn = task.rendererItDraws() }
        val renderer = drawn ?: return task
        renderers += renderer
        return Runnable { if (!forgotten.remove(renderer)) task.run() }
    }

    companion object {
        const val VIEWPORT = "currentViewport"
        const val UI_EXECUTOR = "uiThreadExecutor"
        const val HELPER = "androidx.ink.authoring.internal.CanvasInProgressStrokesRenderHelperV33"
        const val EXECUTOR = "$HELPER\$ScheduledExecutor"
        const val CLOSE = "close"
        const val IS_CLOSED = "isClosed"
        const val RENDERER = "androidx.graphics.CanvasBufferedRendererV34"

        /** From [view]'s ink view down to what has the buffers. */
        val WAY_TO_HELPER = listOf("inProgressShapesView", "initializedState", "renderHelper")

        /** For [view], set up but not yet in a window, or null if Ink isn't built as expected. */
        fun of(
            view: InProgressStrokesView,
            inkThread: Handler,
        ): InkBuffers? =
            try {
                val helper = WAY_TO_HELPER.fold<String, Any>(view) { at, name -> at.readSet(name) }
                // All that is read later is looked up now, so a name that is gone can't crash a page that closes.
                helper.field(VIEWPORT)
                val renderer = Class.forName(RENDERER, false, helper.javaClass.classLoader)
                for (name in listOf(CLOSE, IS_CLOSED)) renderer.getMethod(name)
                InkBuffers(helper, inkThread).also {
                    helper.field(UI_EXECUTOR).set(helper, it.executor(helper.readSet(UI_EXECUTOR)))
                }
            } catch (e: ReflectiveOperationException) {
                AppLog.w("Jetpack Ink isn't built as expected: a page closed while it opens leaves a buffer", e)
                null
            }
    }
}

private fun Any.field(name: String) = javaClass.getDeclaredField(name).apply { isAccessible = true }

private fun Any.read(name: String): Any? = field(name).get(this)

private fun Any.readSet(name: String): Any = read(name) ?: throw NoSuchFieldException("$name is null")

// The task is a lambda of the renderer's own, so one of the things it holds is that renderer.
private fun Runnable.rendererItDraws(): Any? =
    javaClass.declaredFields
        .firstOrNull { it.type.name == InkBuffers.RENDERER }
        ?.apply { isAccessible = true }
        ?.get(this)

private fun Any.call(name: String): Any? = javaClass.getMethod(name).apply { isAccessible = true }.invoke(this)

private fun Any.isClosed() = call(InkBuffers.IS_CLOSED) as Boolean

private fun Any.close() {
    call(InkBuffers.CLOSE)
}
