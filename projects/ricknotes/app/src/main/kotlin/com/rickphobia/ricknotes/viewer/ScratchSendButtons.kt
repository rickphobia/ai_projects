package com.rickphobia.ricknotes.viewer

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.scratch.ScratchPad
import com.rickphobia.ricknotes.core.scratch.ScratchSend
import com.rickphobia.ricknotes.logging.AppLog

private val confidenceLabels =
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
) {
    val context = LocalContext.current.applicationContext
    var choosing by remember(pad, id) { mutableStateOf(false) }
    Box {
        TextButton(onClick = { choosing = true }) { Text(stringResource(R.string.scratch_done)) }
        DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
            confidenceLabels.forEach { (choice, label) ->
                DropdownMenuItem(
                    text = {
                        val percent = choice.confidence
                        Text(if (percent == null) stringResource(label) else stringResource(label, percent))
                    },
                    onClick = {
                        choosing = false
                        sendQuestion(context, pad, id, choice)
                    },
                )
            }
        }
    }
    TextButton(onClick = { sendQuestion(context, pad, id, ScratchSend.STUCK) }) {
        Text(stringResource(R.string.scratch_stuck))
    }
}

internal fun sendQuestion(
    context: Context,
    pad: ScratchPad,
    id: Int,
    choice: ScratchSend,
) {
    pad.send(id, choice) { result ->
        val error = result.exceptionOrNull()
        val message =
            if (error == null) {
                AppLog.i("sent scratch Q$id (${choice.kind})")
                val action = if (choice == ScratchSend.STUCK) R.string.scratch_stuck else R.string.scratch_done
                val percent = choice.confidence?.let { " $it%" }.orEmpty()
                context.getString(R.string.scratch_sent, id, context.getString(action) + percent)
            } else {
                AppLog.e("couldn’t send scratch Q$id", error)
                context.getString(R.string.scratch_send_failed, id)
            }
        context.mainExecutor.execute { Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
    }
}
