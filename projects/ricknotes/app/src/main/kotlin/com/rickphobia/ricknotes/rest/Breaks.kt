package com.rickphobia.ricknotes.rest

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.adapters.settings.SharedPreferencesSettingsSource
import com.rickphobia.ricknotes.core.scratch.Rest
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.logging.AppLog

/** Rings at the end of a break, whether or not the app is open then. */
internal interface Bell {
    /** Rings when [rest] ends. It takes the place of the one set before. */
    fun set(rest: Rest)

    /** Rings now, and shows that the break is over. */
    fun ring(rest: Rest)

    /** Shows that the break is over, without a sound. */
    fun show(rest: Rest)

    /** Nothing rings or shows any more, now or later. */
    fun cancel()
}

/** The one break there can be in the whole app, kept in [settings]. Touched only on the main thread. */
internal class Breaks<S>(
    private val settings: S,
    private val bell: Bell,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val log: (String) -> Unit = AppLog::i,
) where S : SettingsSource, S : SettingsStore {
    /** The break from its first tap until the student is back, also after it rang. Null: there is none. */
    var rest by mutableStateOf(Rest.load(settings))
        private set

    fun begin(new: Rest) {
        keep(new)
        bell.set(new)
        log("a break of ${new.minutes} min")
    }

    /** The student goes on. Returns the break that ended, or null if there was none. */
    fun end(): Rest? {
        val ended = rest ?: return null
        keep(null)
        bell.cancel()
        log("the break ended, ${ended.leftMs(nowMs()) / SECOND_MS} s early")
        return ended
    }

    /** The alarm of the break begun at [timestamp] went off. One that is no longer on never rings. */
    fun rang(timestamp: Long) {
        val on = rest?.takeIf { it.timestamp == timestamp } ?: return
        log("the break is over, ${nowMs() - on.endMs} ms after its end")
        bell.ring(on)
    }

    /** It has rung for long enough. */
    fun quiet(timestamp: Long) {
        rest?.takeIf { it.timestamp == timestamp }?.let(bell::show)
    }

    /** Android forgets alarms when the tablet restarts, and shows nothing from before. */
    fun restarted() {
        val on = rest ?: return
        if (nowMs() < on.endMs + Rest.RING_MS) bell.set(on) else bell.show(on)
    }

    /** The app opened. Its alarm is gone if it was stopped in the tablet's settings. */
    fun opened() {
        rest?.takeUnless { it.isOver(nowMs()) }?.let(bell::set)
    }

    private fun keep(now: Rest?) {
        rest = now
        Rest.save(settings, now)
    }

    companion object {
        private const val SECOND_MS = 1000
        private var app: Breaks<*>? = null

        /** The app's own. */
        fun of(context: Context): Breaks<*> =
            app ?: context.applicationContext.let { own ->
                Breaks(SharedPreferencesSettingsSource.open(own), AndroidBell(own)).also { app = it }
            }
    }
}
