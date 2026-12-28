package com.rickphobia.deskwidget

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.IOException
import java.time.ZonedDateTime

const val KIND = "kind"
const val OF = "of"
const val JUMP = "jump"
private const val VISIT = "visit"

/** The boxes he went through, the last one on top, and what he typed: kept when Android makes the activity anew. */
@Serializable
private data class Visit(
    val trail: List<Box>,
    val draft: Draft = Draft(),
)

/** The one activity for every box: transparent, over the home screen, with the box beside the tapped place. */
class BoxActivity : ComponentActivity() {
    private var visit by mutableStateOf(Visit(emptyList()))
    private var sure by mutableStateOf(Sure())
    private var words by mutableStateOf<String?>(null)
    private var card by mutableStateOf<Answer?>(null)
    private var found by mutableStateOf<Answer?>(null)
    private var asking by mutableStateOf(false)

    /** Which question is the newest: an answer to an older one is dropped. */
    private var asked = 0

    /** Changes up to this number ended before this box was open. */
    private var since = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val kind = Kind.entries.find { it.name == intent.getStringExtra(KIND) }
        if (deskApp.store.state.phone == null || kind == null) {
            startActivity(Intent(this, Settings::class.java))
            finish()
            return
        }
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        since = deskApp.guesses.state.run { if (pending == null) count else count - 1 }
        val left = savedInstanceState?.getString(VISIT)?.let { json.decodeFromString<Visit>(it) }
        val of = intent.getStringExtra(OF).orEmpty()
        if (left == null && kind == Kind.NEEDS && intent.getBooleanExtra(JUMP, false) && tryJumpNow(of)) {
            finish()
            return
        }
        if (left == null) {
            open(Tap.Open(Box(kind, of)))
        } else {
            visit = left
            load(left.trail.last())
        }
        setContent { MaterialTheme(colorScheme = deskColors) { Content() } }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (visit.trail.isNotEmpty()) outState.putString(VISIT, json.encodeToString(visit))
    }

    @Composable
    private fun Content() {
        val state by deskApp.store.states.collectAsStateWithLifecycle()
        val guesses by deskApp.guesses.states.collectAsStateWithLifecycle()
        val ending by deskApp.ended.collectAsStateWithLifecycle()
        LaunchedEffect(ending) { ending?.takeIf { it.number > since }?.let(::ended) }
        LaunchedEffect(sure) {
            delay(sure.left(SystemClock.elapsedRealtime()))
            sure = Sure()
        }
        val box = visit.trail.last()
        val shown = guesses.shown
        val facts =
            Facts(
                tasks = (state.tasks.answer ?: Answer()).guess(shown),
                desk = (state.desk.answer ?: Answer()).guess(shown),
                needs = state.needs.answer?.guess(shown),
                choices = state.choices,
                draft = visit.draft,
                card = card?.guess(shown),
                found = found,
                now = ZonedDateTime.now(),
            )
        val pending = guesses.pending
        val undoable =
            pending != null &&
                pending.sendAt != null &&
                !pending.sent &&
                !pending.unsure &&
                !pending.cancelled
        val failed =
            if (box.feed == Feed.NEEDS) {
                state.needs.error?.takeIf { state.needs.answer != null }?.let { "The last load failed. ${it.words}" }
            } else {
                state[box.feed].error?.let { "The last load failed. ${it.words}" }
            }
        Frame(intent.sourceBounds, ::finish) {
            BoxCard(
                sheet(box, facts),
                Mood(
                    busy = guesses.pending != null,
                    asking = asking,
                    words = words ?: failed,
                    armed = { it is Tap.Send && sure.armed(it.change, SystemClock.elapsedRealtime()) },
                    undoLabel = pending?.label?.takeIf { undoable },
                    undo = if (undoable && pending != null) ({ undo(pending.number) }) else null,
                ),
                back =
                    {
                        visit = visit.copy(trail = visit.trail.dropLast(1))
                        load(visit.trail.last())
                    }.takeIf { visit.trail.size > 1 },
                tap = ::tap,
            )
        }
    }

    private fun ended(ending: Ending) {
        since = ending.number
        words = ending.words
        if (!ending.done) return
        visit = visit.copy(draft = visit.draft.sent(ending.change))
        card = card?.guess(ending.change)
    }

    private fun tap(tap: Tap) {
        when (tap) {
            is Tap.Send -> {
                send(tap.change)
            }

            is Tap.Open -> {
                open(tap)
            }

            is Tap.Write -> {
                visit = visit.copy(draft = tap.draft)
            }

            is Tap.Filter -> {
                store {
                    deskApp.store.update { it.copy(choices = tap.choices) }
                    deskApp.refresh(Feed.TASKS, after = true)
                }
            }

            is Tap.Find -> {
                ask(tap.call) { found = it }
            }

            is Tap.Page -> {
                if (openPage()) finish() else words = "This phone has no browser for the desk's page."
            }

            is Tap.Jump -> {
                runJump(tap.target)
            }
        }
    }

    private fun tryJumpNow(needId: String): Boolean {
        val state = deskApp.store.state
        val need = state.needs.answer?.rows?.firstOrNull { it.id == needId } ?: return false
        val target = jump(need, state.tasks.answer?.cards.orEmpty()) ?: return false
        return if (target is Jump.Card) false else openJump(target)
    }

    private fun runJump(target: Jump) {
        when (target) {
            is Jump.Card -> open(Tap.Open(Box(Kind.CARD, target.id)))
            else -> if (openJump(target)) finish() else words = "No app or browser can open this link."
        }
    }

    private fun open(tap: Tap.Open) {
        // A date typed for one card isn't meant for the next.
        visit = Visit(visit.trail + tap.box, tap.draft ?: visit.draft.copy(date = "", dating = false))
        load(tap.box)
    }

    /** What a box needs when it opens: a card's words, and newer data when the last is over a minute old. */
    private fun load(box: Box) {
        sure = Sure()
        words = null
        card = null
        asking = false
        if (box.kind == Kind.NEEDS || deskApp.store.state[box.feed].old(System.currentTimeMillis())) {
            deskApp.refresh(box.feed, fresh = false)
        }
        if (box.kind == Kind.CARD && box.of.isNotEmpty()) ask(cardCall(box.of)) { card = it }
    }

    private fun send(change: Change) {
        val (next, now) = sure.tap(change, SystemClock.elapsedRealtime())
        sure = next
        if (!now) return
        words = null
        val delayed = change is Change.Answer && change.undoable
        val sendAt = if (delayed) System.currentTimeMillis() + UNDO_FOR else null
        val label = if (change is Change.Answer && delayed) undoLabel(change.who, ZonedDateTime.now()) else null
        store { if (!deskApp.change(change, sendAt, label)) words = "Another change is still on its way." }
    }

    private fun undo(number: Int) {
        store {
            if (deskApp.undo(number)) {
                words = null
            } else {
                words = "Too late to undo."
            }
        }
    }

    private fun store(work: () -> Unit) {
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { work() }
            } catch (error: IOException) {
                Log.e(TAG, "Box storage failed: ${error.javaClass.simpleName}")
                words = "Couldn't save it on this phone. Check its storage."
            }
        }
    }

    /** Asks for something only this box shows. An answer for a box he has left is dropped. */
    private fun ask(
        call: Call,
        show: (Answer) -> Unit,
    ) {
        val phone = deskApp.store.state.phone ?: return
        val box = visit.trail.last()
        val number = ++asked
        asking = true
        words = null
        lifecycleScope.launch {
            val reply = withContext(Dispatchers.IO) { deskApp.door.ask(call, phone) }
            if (number != asked || visit.trail.last() != box) return@launch
            asking = false
            reply.answer?.let(show) ?: run { words = reply.words ?: reply.error?.words }
        }
    }
}

fun Context.openPage(): Boolean = openUrl(Config.page.toString())

fun Context.openJump(target: Jump): Boolean =
    when (target) {
        is Jump.Web -> openUrl(target.url)
        is Jump.App -> openApp(target.pkg) || openUrl(target.fallbackUrl)
        is Jump.Card -> false
    }

private fun Context.openApp(pkg: String): Boolean =
    try {
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return false
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

private fun Context.openUrl(url: String): Boolean =
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
