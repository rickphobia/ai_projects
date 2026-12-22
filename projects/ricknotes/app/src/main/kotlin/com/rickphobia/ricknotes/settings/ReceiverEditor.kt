package com.rickphobia.ricknotes.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.settings.InvalidSettingException
import com.rickphobia.ricknotes.core.settings.ReceiverAddress

/** The receiver's address, checked as it is typed and kept on Save. Saved empty, instant Send is off. */
@Composable
fun ReceiverEditor(
    saved: ReceiverAddress?,
    onSave: (ReceiverAddress?) -> Unit,
) {
    var typed by rememberSaveable { mutableStateOf(saved?.text.orEmpty()) }
    val focus = LocalFocusManager.current
    val checked = check(typed)
    val changed = checked.problem == null && checked.address != saved
    val save = {
        if (changed) onSave(checked.address)
        focus.clearFocus()
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = stringResource(R.string.instant_send), style = MaterialTheme.typography.titleMedium)
        Text(text = stringResource(R.string.instant_send_help), style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            modifier = Modifier.widthIn(min = 480.dp),
            label = { Text(stringResource(R.string.receiver_address)) },
            placeholder = { Text(stringResource(R.string.receiver_example)) },
            supportingText = {
                val state = if (saved == null) R.string.instant_send_off else R.string.instant_send_on
                Text(checked.problem?.let { stringResource(R.string.receiver_problem, it) } ?: stringResource(state))
            },
            isError = checked.problem != null,
            singleLine = true,
            keyboardOptions =
                KeyboardOptions(
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                ),
            keyboardActions = KeyboardActions(onDone = { save() }),
        )
        OutlinedButton(onClick = save, enabled = changed) { Text(stringResource(R.string.save)) }
    }
}

private class CheckedAddress(
    val address: ReceiverAddress?,
    val problem: String?,
)

private fun check(typed: String): CheckedAddress =
    try {
        CheckedAddress(ReceiverAddress.parse(typed), null)
    } catch (e: InvalidSettingException) {
        CheckedAddress(null, e.reason)
    }
