package com.rickphobia.ricknotes.start

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.rickphobia.ricknotes.R

@Composable
internal fun StartButton() {
    TextButton(onClick = LocalStart.current.start) { Text(stringResource(R.string.start), maxLines = 1) }
}
