package com.rickphobia.deskwidget

import android.app.Application
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class DeskApp : Application() {
    /** What the desk last answered. */
    val store by lazy { Store(this, "state.json", State.serializer(), State()) }

    /** The change on its way, in a file of its own. One left by an app that was stopped is no longer sure. */
    val guesses by lazy { Store(this, "guess.json", Guesses.serializer(), Guesses(), Guesses::unsure) }

    /** Notification and wake state, kept across restarts. */
    val notify by lazy { Store(this, "notify.json", NotifyState.serializer(), NotifyState()) }

    /** How the last change ended, for the box that is open. */
    val ended = MutableStateFlow<Ending?>(null)
    val door = Door(Config.door)
    val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val widgets by lazy { Widgets(this) }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        // A change the last process didn't finish: read the desk again (or report Undo cancelled). It isn't sent again.
        background.launch { if (guesses.state.pending != null) sendPending() }
    }
}

val Context.deskApp get() = applicationContext as DeskApp
