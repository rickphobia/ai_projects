package com.rickphobia.ricknotes.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rickphobia.ricknotes.core.settings.InvalidSettingException
import com.rickphobia.ricknotes.core.settings.ReceiverAddress
import com.rickphobia.ricknotes.core.settings.SettingsSource
import com.rickphobia.ricknotes.core.settings.SettingsStore
import com.rickphobia.ricknotes.logging.AppLog

/** The receiver's address as the screens see it: loaded once, saved on every change. Null means off. */
class ReceiverSetting<S>(
    private val settings: S,
) where S : SettingsSource, S : SettingsStore {
    var address by mutableStateOf(load())
        private set

    fun change(address: ReceiverAddress?) {
        ReceiverAddress.save(settings, address)
        AppLog.i("instant Send: ${if (address == null) "off" else "on"}")
        this.address = address
    }

    // A broken stored address mustn't stop a Send: it goes by the sync until the owner types a new one.
    private fun load(): ReceiverAddress? =
        try {
            ReceiverAddress.load(settings)
        } catch (e: InvalidSettingException) {
            AppLog.w("stored receiver address unusable, turning instant Send off: it ${e.reason}")
            null
        }
}
