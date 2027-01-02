package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.scratch.AiItem
import com.rickphobia.ricknotes.core.scratch.AiItems
import com.rickphobia.ricknotes.core.scratch.AiItemsSeen
import com.rickphobia.ricknotes.core.scratch.Ask
import com.rickphobia.ricknotes.core.scratch.Asks
import com.rickphobia.ricknotes.core.scratch.Lesson
import com.rickphobia.ricknotes.core.scratch.Lessons
import com.rickphobia.ricknotes.core.scratch.Reply
import com.rickphobia.ricknotes.core.scratch.SideTurns
import com.rickphobia.ricknotes.core.scratch.WritingSide
import com.rickphobia.ricknotes.logging.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

// One that the sync brings later than this turns nothing: nobody is waiting for it.
private const val RECENT_MS = 24 * 60 * 60 * 1000L

// By Pane and Document, while the app runs, so a restarted screen doesn't forget that the student is
// writing. Touched only on the main thread.
private val turnsByTab = mutableMapOf<Pair<Int, String>, SideTurns>()

/** What turns the writing side of the Tab of [path] in the Pane at place [pane]. */
internal fun sideTurnsOf(
    pane: Int,
    path: String,
): SideTurns = turnsByTab.getOrPut(pane to path) { SideTurns() }

// The picture of an Ask is drawn right after its marker. Shown without it before then, the row would
// grow later and push its end, and so the answer, out of view.
private const val PICTURE_COMES_MS = 10_000L

/** One Document's Lessons and the student's own Asks, and the order the AI panel lists them in with the Replies. */
internal class AiSource(
    val lessons: Lessons,
    val asks: Asks,
    val order: AiItems,
)

/**
 * The AI panel beside [panel]: what it lists, how far it is read, and which writing side what arrives
 * [turns] to. While [penIsBusy] nothing turns.
 */
internal class AiState(
    private val panel: ScratchPanelState,
    private val replies: ReplyShelfState,
    private val source: AiSource,
    private val turns: SideTurns,
    private val penIsBusy: () -> Boolean,
    private val log: (String, Throwable?) -> Unit = { text, e -> if (e == null) AppLog.i(text) else AppLog.w(text, e) },
) {
    /** Cached Lessons reader shared with the Notes button. */
    internal val lessons: Lessons get() = source.lessons

    /** Null until the first look. */
    var seen by mutableStateOf<AiItemsSeen?>(null)
        private set

    /** The sides with something new that the student hasn't turned to. */
    var dots by mutableStateOf(emptySet<WritingSide>())
        private set
    val list = LazyListState()

    // The first new item, until the list has it and is scrolled there.
    internal var bringing: String? = null
        private set

    // Read on the screen, but not yet noted on disk.
    private var read = emptySet<String>()
    private var known: Set<Long>? = null
    private var failed = false

    /**
     * Looks once, right after the asked questions, of which the one asked at [askedMs] just arrived.
     * Returns whether a Lesson arrived.
     */
    suspend fun look(askedMs: Long?): Boolean {
        if (!panel.aiOpen) {
            // What arrives while the panel is off is read there later, and turns nothing.
            known = null
            return false
        }
        askedMs?.let { turns.arrived(WritingSide.SCRATCH_PAD, it) }
        val taught = replies.look() && list()
        when (turns.turn(panel.side, penIsBusy())) {
            WritingSide.PAGE -> {
                panel.fold()
            }

            WritingSide.SCRATCH_PAD -> {
                panel.open()
            }

            null -> {}
        }
        dots = turns.dots
        return taught
    }

    private suspend fun list(): Boolean {
        val answers = replies.seen.replies
        val noted = read
        try {
            val (lessons, now) =
                withContext(Dispatchers.IO) {
                    val lessons = source.lessons.look()
                    val asks = source.asks.look()
                    val shown = asks.filter { it.picture != null || isOld(it) }
                    val listed = source.order.list(lessons, answers, noted, shown)
                    // One not shown yet was asked all the same: new ink is what comes after it.
                    val latestMs = maxOf(listed.latestMs, asks.lastOrNull()?.timestamp ?: 0)
                    lessons to listed.copy(latestMs = latestMs)
                }
            read = read - noted
            val taught = arrived(lessons)
            show(now.copy(unread = now.unread - read))
            failed = false
            return taught
        } catch (e: IOException) {
            // What was seen stays. Logged once, not at every look.
            if (!failed) log("couldn't list what the study chat wrote", e)
            failed = true
            return false
        }
    }

    private fun isOld(ask: Ask) = panel.clock.nowMs() - ask.timestamp >= PICTURE_COMES_MS

    private fun arrived(lessons: List<Lesson>): Boolean {
        val ids = lessons.mapTo(mutableSetOf()) { it.id }
        val new = known?.let { ids - it }.orEmpty().filter { panel.clock.nowMs() - it < RECENT_MS }
        known = ids
        val newest = new.maxOrNull() ?: return false
        log("a Lesson arrived", null)
        turns.arrived(WritingSide.PAGE, newest)
        return true
    }

    private fun show(now: AiItemsSeen) {
        val before = seen
        if (now == before) return
        // One still to be scrolled to is the end the student was at.
        val atEnd = bringing != null || !list.canScrollForward
        seen = now
        if (before == null) {
            list.requestScrollToItem(now.opensAt)
        } else {
            bringing = bringing ?: itemToBring(before.items, now.items, atEnd)
        }
    }

    /**
     * Scrolls to what is new. Only once the list shows [seen]: asked sooner, it looks for the item among
     * the old ones if a frame comes in between, as while the pen writes, and stays where it is.
     */
    suspend fun bringNew() {
        val index = seen?.items.orEmpty().indexOfFirst { it.key == bringing }
        if (index >= 0) list.scrollToItem(index)
        bringing = null
    }

    /** The ends of the items [keys] were on the screen. */
    fun passed(keys: Set<String>) {
        val before = seen ?: return
        val new = keys intersect before.unread
        if (new.isEmpty()) return
        read = read + new
        seen = before.copy(unread = before.unread - new)
    }

    /** Whether the Question [reply] answers is still in the pad, and not a blank page with its number. */
    fun hasQuestion(reply: Reply): Boolean {
        val current = panel.held ?: return false
        val pad = current.revision.let { current.pad }
        val id = reply.questionId
        return id in pad.ids && replies.seen.of(id, pad.question(id).strokes.isNotEmpty()).isNotEmpty()
    }

    /** The student sees [side] now. */
    fun shown(side: WritingSide) {
        log("beside the AI panel: $side", null)
        turns.shown(side)
        dots = turns.dots
    }
}

/**
 * The key of the item of [now] to scroll to, if any. What is new comes into view by itself only if the
 * list was at its end, but an own question always does: nothing else tells where it went.
 */
internal fun itemToBring(
    before: List<AiItem>,
    now: List<AiItem>,
    atEnd: Boolean,
): String? {
    val old = before.mapTo(mutableSetOf()) { it.key }
    val new = now.takeLastWhile { it.key !in old }
    return (if (atEnd) new.firstOrNull() else new.lastOrNull { it.content is Ask })?.key
}
