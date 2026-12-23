package com.rickphobia.ricknotes.viewer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.scratch.Asked
import com.rickphobia.ricknotes.core.scratch.AskedLink
import com.rickphobia.ricknotes.core.scratch.AskedQuestions
import com.rickphobia.ricknotes.core.scratch.AskedQueue
import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException

private const val LOOK_INTERVAL_MS = 2_000L

/**
 * The study chat's questions for the Document of [panel], and which of them still have no page. One
 * that arrives opens by itself, but never takes a page away that is being written on: then it waits
 * for a tap on the badge. [heightOf] measures a question as it will be drawn.
 */
internal class AskedState(
    private val panel: ScratchPanelState,
    private val folder: AskedQuestions,
    private val queue: AskedQueue,
    private val penIsBusy: () -> Boolean,
    private val heightOf: suspend (Asked) -> Float,
    private val log: (String, Throwable?) -> Unit = { text, e -> if (e == null) AppLog.i(text) else AppLog.w(text, e) },
) {
    private var failed = false

    /** The question that opens by itself as soon as the pen is away. */
    private var arriving: Long? = queue.showing

    /** Every asked question there is, answered ones too. Null until the first look. */
    var seen by mutableStateOf<List<Asked>?>(null)
        private set

    private var skipped by mutableStateOf(emptySet<Long>())

    /** Those without a page that weren't passed over. */
    fun waiting(): List<Asked> {
        val pad = panel.held?.pad ?: return emptyList()
        val onPages = pad.ids.mapNotNull { pad.question(it).asked?.askedId }.toSet()
        return seen.orEmpty().filter { it.id !in onPages && it.id !in skipped }
    }

    /** Looks again and again until cancelled, as for Replies. [then] gets what each look returned. */
    suspend fun watch(then: suspend (Long?) -> Unit) {
        while (true) {
            then(look())
            delay(LOOK_INTERVAL_MS)
        }
    }

    /** Looks once, and returns when the oldest question that just arrived was asked, or null for none. */
    internal suspend fun look(): Long? {
        // Without the pad every question would look new.
        if (panel.held == null || !read()) return null
        val waiting = waiting()
        val arrived = queue.arrived(waiting.map { it.id })
        // It has its page, so it must not hold back one that comes right behind it.
        if (waiting.none { it.id == arriving }) arriving = null
        arrived?.let {
            log("a question arrived, ${waiting.size} waiting", null)
            if (arriving == null) arriving = it
        }
        val next = waiting.firstOrNull { it.id == arriving }
        // Once there is something unsent on the page, the badge has it for good.
        if (next == null || !panel.givesWay) arriving = null
        if (next != null && mayOpen()) show(next) { mayOpen() }
        queue.showing = panel.link?.askedId ?: arriving
        return arrived
    }

    private suspend fun read(): Boolean {
        try {
            val (questions, noted) = withContext(Dispatchers.IO) { folder.look() to folder.skipped() }
            skipped = skipped + noted
            seen = questions
            failed = false
        } catch (e: IOException) {
            // Logged once, not at every look.
            if (!failed) log("couldn't look for asked questions", e)
            failed = true
        }
        return !failed
    }

    /** The badge was tapped: goes to the next question without a page. */
    suspend fun openNext() {
        val waiting = waiting()
        val next = queue.next(waiting.map { it.id }, panel.link?.askedId) ?: return
        show(waiting.first { it.id == next }) { true }
    }

    /**
     * Next went on from the page showing. An asked question that has no ink under it is passed over for
     * good: no badge leads to it any more.
     */
    suspend fun skip() {
        val id = panel.link?.askedId?.takeIf { panel.hasNoInk } ?: return
        skipped = skipped + id
        try {
            withContext(NonCancellable + Dispatchers.IO) { folder.skip(id) }
        } catch (e: IOException) {
            log("couldn't note a passed question", e)
        }
    }

    private fun mayOpen() = panel.givesWay && !penIsBusy()

    private suspend fun show(
        asked: Asked,
        still: () -> Boolean,
    ) {
        val link = AskedLink(asked.id, heightOf(asked))
        // Measuring takes a moment, and writing may have begun in it.
        if (still()) panel.showAsked(link)
    }

    /** The question [askedId] needs [heightPt] now: its picture came after its words, say. */
    fun fits(
        askedId: Long,
        heightPt: Float,
    ) {
        val link = panel.link?.takeIf { it.askedId == askedId } ?: return
        if (link.headPt != heightPt && !penIsBusy()) panel.refit(link.copy(headPt = heightPt))
    }
}
