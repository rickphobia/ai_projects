package com.rickphobia.deskwidget

import android.app.Application
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class DeskApp : Application() {
    val store by lazy { Store(this) }
    val door = Door(Config.door)
    val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val widgets by lazy { Widgets(this) }
}

val Context.deskApp get() = applicationContext as DeskApp
