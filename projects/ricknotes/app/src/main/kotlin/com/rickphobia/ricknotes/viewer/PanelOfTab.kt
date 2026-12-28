package com.rickphobia.ricknotes.viewer

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.rickphobia.ricknotes.adapters.settings.SharedPreferencesScratchViews
import com.rickphobia.ricknotes.core.scratch.AiItems
import com.rickphobia.ricknotes.core.scratch.Asks
import com.rickphobia.ricknotes.core.scratch.Lessons
import com.rickphobia.ricknotes.core.scratch.ReceivedItems
import com.rickphobia.ricknotes.core.session.SharedSessions
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.ink.SaveThread
import com.rickphobia.ricknotes.logging.AppLog
import com.rickphobia.ricknotes.rest.Breaks
import java.io.File

private val pads = SharedSessions<OpenPad>({ it.pad }, SaveThread::run)

/** The scratch panel of [tab], as it was left. Its Sends also go straight to [receiver] when there is one. */
@Composable
internal fun rememberScratchPanel(
    tab: DocumentTab,
    receiver: ReceiverAddress?,
): ScratchPanel {
    val path = tab.pdf.path
    val pane = tab.pane
    val context = LocalContext.current.applicationContext
    return remember(path, pane, receiver) {
        val views = SharedPreferencesScratchViews.open(context)
        val state = ScratchPanelState(path, pane, pads, SaveThread, views)
        val received = ReceivedItems(receivedFolder(context).toPath(), File(path).toPath())
        val breaks = Breaks.of(context)
        val asked = AskedPanel.of(context, tab, state, receiver, received)
        val waiting = waitingOf(context, path)
        val picture = questionPictures(context, asked::find)
        val circleAsk = circleAskOf(path)
        state.onAllClosed = circleAsk::turnOff
        val tapped = {
            circleAsk.settle()
            tab.turns.sent()
            breaks.end()
            Unit
        }
        val sender = QuestionSender.of(tab.pdf.treePath, receiver, waiting, tapped, picture)
        val asks = Asks(File(path).toPath(), received.asks) { file, e -> AppLog.w("couldn't read ${file.fileName}", e) }
        val shelf = AskShelf(asks, sendThreads, picture, ::cutPicture)
        val ask = AskSender.of(tab.pdf.treePath, receiver, shelf, waiting, tapped)
        val replies = ReplyShelfState(path, received.replies)
        val pen = PenNearby()
        val next = NextState(state, sender, nextTapsOf(path), breaks)
        // During a break nothing turns.
        val isHeld = { pen.keepsWhatShows() || breaks.rest != null }
        val ai = AiState(state, replies, aiSource(path, received, asks), tab.turns, isHeld)
        val show = { note: Int -> Toast.makeText(context, note, Toast.LENGTH_LONG).show() }
        val study =
            StudyTaps(
                StudyPlace(tab.pdf.treePath, path, receiver != null),
                state,
                sender,
                StudyState(stopOf(path), breaks, circleAsk::settle),
                show,
            )
        val sending = Sending(sender, ask, next, waiting, study, circleAsk)
        ScratchPanel(state, replies, asked, tab, sending, BesideAi(ai, pen))
    }
}

private fun aiSource(
    path: String,
    received: ReceivedItems,
    asks: Asks,
) = AiSource(
    Lessons(File(path).toPath(), received.lessons) { file, e ->
        AppLog.w("couldn't read Lesson ${file.path.fileName}", e)
    },
    asks,
    AiItems(received.aiRecord) { AppLog.w("couldn't keep what was read", it) },
)
