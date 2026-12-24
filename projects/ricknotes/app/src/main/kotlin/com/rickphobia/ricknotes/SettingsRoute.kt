package com.rickphobia.ricknotes

import androidx.compose.runtime.Composable
import com.rickphobia.ricknotes.settings.PenSettings
import com.rickphobia.ricknotes.settings.PenSettingsEditor
import com.rickphobia.ricknotes.settings.ReceiverEditor
import com.rickphobia.ricknotes.settings.ReceiverSetting
import com.rickphobia.ricknotes.settings.SettingsActions
import com.rickphobia.ricknotes.settings.SettingsScreen

/** What the Settings screen [route] can do, going to other screens with [go]. */
internal fun settingsActions(
    route: Screen.Settings,
    changeFolder: () -> Unit,
    shareLog: () -> Unit,
    go: (Screen) -> Unit,
) = SettingsActions(
    changeFolder = changeFolder,
    openPenTest = { go(Screen.PenTest(route.studyFolder)) },
    shareLog = shareLog,
    back = { go(Screen.Home(route.studyFolder)) },
)

/** The Settings screen of [route], editing the [pen]'s settings and [receiver] in place. */
@Composable
internal fun SettingsRoute(
    route: Screen.Settings,
    pen: PenSettings<*>,
    receiver: ReceiverSetting<*>,
    actions: SettingsActions,
) {
    SettingsScreen(
        studyFolder = route.studyFolder,
        pen = { PenSettingsEditor(pen) },
        receiver = { ReceiverEditor(receiver.address, receiver::change) },
        actions = actions,
    )
}
