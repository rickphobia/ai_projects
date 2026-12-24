package com.rickphobia.ricknotes.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.core.scratch.SendMarkerFailed
import com.rickphobia.ricknotes.toolbar.MenuOverPage

/** What Done offers, in the order shown. Stuck asks nothing. */
internal val confidenceLabels =
    listOf(
        ScratchSend.GUESS to R.string.scratch_guess,
        ScratchSend.UNSURE to R.string.scratch_unsure,
        ScratchSend.FAIRLY_SURE to R.string.scratch_fairly_sure,
        ScratchSend.SURE to R.string.scratch_sure,
        ScratchSend.SKIP to R.string.scratch_skip,
    )

@Composable
internal fun ScratchSendButtons(
    pad: ScratchPad,
    id: Int,
    sender: QuestionSender,
) {
    var choosing by remember(pad, id) { mutableStateOf(false) }
    Box {
        TextButton(onClick = { choosing = true }) { Text(stringResource(R.string.scratch_done)) }
        MenuOverPage(expanded = choosing, onDismissRequest = { choosing = false }) {
            confidenceLabels.forEach { (choice, label) ->
                DropdownMenuItem(
                    text = {
                        val percent = choice.confidence
                        Text(if (percent == null) stringResource(label) else stringResource(label, percent))
                    },
                    onClick = {
                        choosing = false
                        sender.send(pad, id, choice)
                    },
                )
            }
        }
    }
    TextButton(onClick = { sender.send(pad, id, ScratchSend.STUCK) }) {
        Text(stringResource(R.string.scratch_stuck))
    }
}

/** What the student is told after a send that ended with [error], or worked. */
internal fun sendNote(
    id: Int,
    choice: ScratchSend,
    error: Throwable?,
    text: (Int, Array<Any>) -> String,
): String =
    when (error) {
        null -> {
            choiceNote(R.string.scratch_sent, id, choice, text)
        }

        is SendMarkerFailed -> {
            text(R.string.scratch_marker_failed, arrayOf(id))
        }

        else -> {
            text(R.string.scratch_send_failed, arrayOf(id))
        }
    }

/** [note] about the Question, naming the button pressed and the Confidence. */
internal fun choiceNote(
    note: Int,
    id: Int,
    choice: ScratchSend,
    text: (Int, Array<Any>) -> String,
): String {
    val action =
        when (choice) {
            ScratchSend.STUCK -> R.string.scratch_stuck
            ScratchSend.ASK -> R.string.ask
            else -> R.string.scratch_done
        }
    val percent = choice.confidence?.let { " $it%" }.orEmpty()
    return text(note, arrayOf(id, text(action, emptyArray()) + percent))
}
