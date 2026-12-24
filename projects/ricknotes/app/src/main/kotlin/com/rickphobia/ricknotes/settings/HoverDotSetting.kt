package com.rickphobia.ricknotes.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rickphobia.ricknotes.R
import com.rickphobia.ricknotes.core.settings.HoverDotSwitch
import com.rickphobia.ricknotes.core.settings.InvalidSettingException
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.logging.AppLog

/** Whether a dot shows where a hovering pen will land, as the screens see it: loaded once, saved on every change. */
class HoverDotSetting<S>(
    private val settings: S,
) where S : SettingsSource, S : SettingsStore {
    var on by mutableStateOf(load())
        private set

    fun change(on: Boolean) {
        HoverDotSwitch.save(settings, on)
        AppLog.i("hover dot: ${if (on) "on" else "off"}")
        this.on = on
    }

    private fun load(): Boolean =
        try {
            HoverDotSwitch.load(settings)
        } catch (e: InvalidSettingException) {
            AppLog.w("stored hover dot switch unusable, turning it on: ${e.message}")
            true
        }
}

@Composable
fun HoverDotEditor(
    on: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SettingSwitch(stringResource(R.string.hover_dot), on, onChange)
        Text(text = stringResource(R.string.hover_dot_help), style = MaterialTheme.typography.bodySmall)
    }
}
