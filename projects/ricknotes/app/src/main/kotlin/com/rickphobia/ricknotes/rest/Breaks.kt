package com.rickphobia.ricknotes.rest

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.adapters.settings.SharedPreferencesSettingsSource
import com.rickphobia.ricknotes.core.scratch.BACK
import com.rickphobia.ricknotes.core.scratch.REST
import com.rickphobia.ricknotes.core.scratch.Rest
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.settings.ReceiverSetting
import com.rickphobia.ricknotes.viewer.settleCircleAsk
import java.util.concurrent.CompletableFuture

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
    private val teller: BreakTeller,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val log: (String) -> Unit = AppLog::i,
) where S : SettingsSource, S : SettingsStore {
    /** The break from its first tap until the student is back, also after it rang. Null: there is none. */
    var rest by mutableStateOf(Rest.load(settings))
        private set

    /** Whether there is time left of a break. */
    val isRunning: Boolean get() = rest?.isOver(nowMs()) == false

    /** Begins a break of so many [minutes] on the Document at tree path [document], the PDF at [pdf]. */
    fun begin(
        document: String,
        pdf: String,
        minutes: Int,
    ) {
        val new = Rest(document, pdf, nowMs(), minutes, isTold = teller.can(REST))
        keep(new)
        bell.set(new)
        log("a break of $minutes min")
        if (new.isTold) teller.began(new)
    }

    /** "I'm back". What this returns ends once the study chat was told, or at once if it isn't to be. */
    fun back(): CompletableFuture<*> {
        val ended = end()
        // End the break first so settling a pending Ask can't clear it before Back is queued.
        ended?.let { settleCircleAsk(it.pdf) }
        // Told of the Rest, it takes a Back too, also when this app was started since and hasn't heard so.
        return ended?.takeIf { it.isTold || teller.can(BACK) }?.let { teller.back(it, nowMs()) }
            ?: CompletableFuture.completedFuture(Unit)
    }

    /** "I'm back" on the notification of the break begun at [timestamp]. */
    fun back(timestamp: Long) {
        if (rest?.timestamp == timestamp) back()
    }

    /**
     * Ends the break here, as the student sends something else: the study chat takes any tap as the end.
     * Returns the break, or null if there was none.
     */
    fun end(): Rest? {
        val ended = rest ?: return null
        keep(null)
        bell.cancel()
        log("the break ended with ${ended.leftMs(nowMs()) / SECOND_MS} s left")
        return ended
    }

    /** The alarm of the break begun at [timestamp] went off. One that is no longer on never rings. */
    fun rang(timestamp: Long) {
        val on = rest?.takeIf { it.timestamp == timestamp } ?: return
        log("the break is over, ${nowMs() - on.endMs} ms after its end")
        val rung = on.copy(hasRung = true)
        keep(rung)
        bell.ring(rung)
    }

    /** It has rung for long enough. */
    fun quiet(timestamp: Long) {
        rest?.takeIf { it.timestamp == timestamp }?.let(bell::show)
    }

    /**
     * The tablet restarted and was unlocked, or the app was updated: alarms and notifications are gone.
     * An end that nothing rang for rings now, unless that is long ago.
     */
    fun restarted() {
        val on = rest ?: return
        if (on.ringsLate(nowMs())) bell.set(on) else bell.show(on)
    }

    /** The app opened. The alarm is gone if the app was stopped in the tablet's settings. */
    fun opened() {
        rest?.takeUnless { it.isOver(nowMs()) }?.let(bell::set)
    }

    /** The Document at [oldPdf] is now the PDF at [pdf], at tree path [document]. */
    fun moved(
        oldPdf: String,
        document: String,
        pdf: String,
    ) {
        rest?.takeIf { it.pdf == oldPdf }?.let { keep(it.copy(document = document, pdf = pdf)) }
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
                val settings = SharedPreferencesSettingsSource.open(own)
                // Read at each break, as the setting's own screen may have changed it.
                val teller = ChatTeller.of(own) { ReceiverSetting(settings).address }
                Breaks(settings, AndroidBell(own), teller).also { app = it }
            }

        /** As [moved], for the app's own break. */
        fun documentMoved(
            oldPdf: String,
            document: String,
            pdf: String,
        ) {
            app?.moved(oldPdf, document, pdf)
        }
    }
}
