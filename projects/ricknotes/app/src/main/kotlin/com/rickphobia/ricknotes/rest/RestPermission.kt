package com.rickphobia.ricknotes.rest

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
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
import com.rickphobia.ricknotes.adapters.settings.SharedPreferencesSettingsSource

private const val ASKED_KEY = "rest_asked"

/**
 * To be called when a break began. The first time ever, it asks for leave to notify, which the bell needs
 * while the app is closed. Without it, each time, it says that the break only rings on the open app.
 */
@Composable
internal fun rememberBellCheck(): () -> Unit {
    val context = LocalContext.current
    val settings = remember { SharedPreferencesSettingsSource.open(context.applicationContext) }
    var explaining by remember { mutableStateOf(false) }
    val sayOnlyOpen = { Toast.makeText(context, R.string.rest_only_open, Toast.LENGTH_LONG).show() }
    val ask =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isAllowed ->
            if (!isAllowed) sayOnlyOpen()
        }
    if (explaining) {
        val refuse = {
            explaining = false
            sayOnlyOpen()
        }
        val allow = {
            explaining = false
            ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        AlertDialog(
            onDismissRequest = refuse,
            title = { Text(stringResource(R.string.rest_ask_title)) },
            text = { Text(stringResource(R.string.rest_ask)) },
            confirmButton = { TextButton(allow) { Text(stringResource(R.string.rest_ask_yes)) } },
            dismissButton = { TextButton(refuse) { Text(stringResource(R.string.rest_ask_no)) } },
        )
    }
    return {
        if (!AndroidBell.canNotify(context)) {
            if (settings.read(ASKED_KEY) == null) {
                settings.write(ASKED_KEY, "true")
                explaining = true
            } else {
                sayOnlyOpen()
            }
        }
    }
}
