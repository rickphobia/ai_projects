package com.rickphobia.ricknotes.rest

import android.content.Context
import android.media.Ringtone
import android.media.RingtoneManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/** The alarm sound from the app itself, only while it is on the screen. */
internal class AppSound(
    private val context: Context,
) {
    private var playing: Ringtone? = null

    fun start() {
        if (!isOnScreen) return
        stop()
        val alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        playing =
            RingtoneManager.getRingtone(context, alarm)?.apply {
                audioAttributes = asAlarm
                isLooping = true
                play()
            }
    }

    fun stop() {
        playing?.stop()
        playing = null
    }

    companion object {
        private var isOnScreen = false
    }

    /** Follows the app's window. */
    object OnScreen : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            isOnScreen = true
        }

        override fun onStop(owner: LifecycleOwner) {
            isOnScreen = false
        }
    }
}
