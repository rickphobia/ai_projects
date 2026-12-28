package com.rickphobia.ricknotes.viewer

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.BACK
import com.rickphobia.ricknotes.core.scratch.ItemAbout
import com.rickphobia.ricknotes.core.scratch.NEXT
import com.rickphobia.ricknotes.core.scratch.START
import com.rickphobia.ricknotes.core.scratch.STOP
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.scratch.Waiting
import com.rickphobia.ricknotes.core.scratch.WaitingLine
import kotlinx.coroutines.delay

/** Two rows of small print, for a panel too narrow to have the line between its buttons. */
internal val SLOT_HEIGHT = 36.dp

private const val MAX_ROWS = 3
private const val DOTS = 3
private const val DOT_STEP_MS = 500L
private const val FAINT = 0.3f

/** What the last tap waits for, in whatever room there is: empty while nothing waits. */
@Composable
internal fun WaitingRow(state: WaitingState) =
    Row(Modifier.fillMaxSize().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val line = state.line ?: return@Row
        val context = LocalContext.current
        if (line.says.isMoving) MovingDots()
        Text(
            line.words(context::text),
            Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.bodySmall,
            maxLines = MAX_ROWS,
            overflow = TextOverflow.Ellipsis,
        )
        if (line.more > 0) {
            val more = stringResource(R.string.waiting_more, line.more)
            Text(more, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelMedium)
        }
        // Only here, so a dot of the pen near the page's end doesn't take the line away.
        val hide = Modifier.width(32.dp).fillMaxHeight().clickable { state.hide(line.tap) }
        Box(hide, contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.waiting_hide), Modifier.size(16.dp))
        }
    }

@Suppress("SpreadOperator") // getString only takes varargs, and there is one line.
private fun Context.text(
    id: Int,
    args: Array<Any>,
): String = getString(id, *args)

/** One dot after the other. A spinner would draw the window anew all the time, also while the pen writes. */
@Composable
private fun MovingDots() {
    val step = produceState(0) { while (true) delay(DOT_STEP_MS).also { value = (value + 1) % DOTS } }
    val colour = MaterialTheme.colorScheme.primary
    Canvas(Modifier.padding(end = 4.dp).size(width = 15.dp, height = 5.dp)) {
        repeat(DOTS) { dot ->
            val alpha = if (dot == step.value) 1f else FAINT
            drawCircle(colour, size.height / 2, center.copy(x = size.width * (2 * dot + 1) / (2 * DOTS)), alpha)
        }
    }
}

private val signalNames =
    mapOf(NEXT to R.string.next, START to R.string.start, STOP to R.string.stop, BACK to R.string.signal_back)

private val ownWords =
    mapOf(
        // Nobody can open a chat for a Start by hand: this one's failed to open.
        (START to Waiting.NO_CHAT) to R.string.waiting_start_no_chat,
        (STOP to Waiting.NO_CHAT) to R.string.waiting_stop_no_chat,
        (STOP to Waiting.WORKING) to R.string.waiting_stop_working,
    )

/** The line in plain words. */
internal fun WaitingLine.words(text: (Int, Array<Any>) -> String): String {
    val template = ownWords[tap.kind to says] ?: says.words
    val words = text(template, if (says == Waiting.NO_REPLY) arrayOf(name(text), minutes) else arrayOf(name(text)))
    // From the first minute on, as a study chat that looks busy may have forgotten it.
    val timed = minutes > 0 && says.hasTime
    return if (timed) text(R.string.waiting_minutes, arrayOf(words, minutes)) else words
}

private fun WaitingLine.name(text: (Int, Array<Any>) -> String): String {
    signalNames[tap.kind]?.let { return text(it, emptyArray()) }
    val question = questionId
    val item = about
    val place =
        when {
            question != null -> text(R.string.scratch_question, arrayOf(question))
            item != null -> item.labelText(text)
            else -> text(R.string.ask_page, arrayOf(pageNumber ?: 0))
        }
    return if (tap.kind == ScratchSend.ASK.kind) text(R.string.waiting_ask, arrayOf(place)) else place
}

private fun ItemAbout.labelText(text: (Int, Array<Any>) -> String): String {
    val (id, arg) = labelResource()
    return text(id, if (arg == null) emptyArray() else arrayOf(arg))
}

private val Waiting.hasTime: Boolean
    get() =
        when (this) {
            Waiting.NOT_SENT, Waiting.SENDING, Waiting.NO_REPLY -> false
            else -> true
        }

private val Waiting.words: Int
    get() =
        when (this) {
            Waiting.NOT_SENT -> R.string.waiting_not_sent
            Waiting.SENDING -> R.string.waiting_sending
            Waiting.UNREACHABLE -> R.string.waiting_unreachable
            Waiting.NO_CHAT -> R.string.waiting_no_chat
            Waiting.NO_REPLY -> R.string.waiting_no_reply
            Waiting.WORKING -> R.string.waiting_working
            Waiting.BY_SYNC -> R.string.waiting_by_sync
            Waiting.TOO_BIG -> R.string.waiting_too_big
            Waiting.SAVED -> R.string.waiting_saved
            Waiting.SENT -> R.string.waiting_sent
        }
