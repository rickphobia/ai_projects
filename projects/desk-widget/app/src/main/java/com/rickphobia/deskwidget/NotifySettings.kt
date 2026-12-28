package com.rickphobia.deskwidget

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.unifiedpush.android.connector.UnifiedPush

@Composable
fun NotificationsSection(
    activity: Activity,
    app: DeskApp,
    busy: Boolean,
    requestPermission: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onTest: () -> Unit,
) {
    val notifyState by app.notify.states.collectAsStateWithLifecycle()
    val hasPermission = activity.canPostNotifications()
    val needsPermission =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Notifications", style = MaterialTheme.typography.titleMedium, color = deskColors.primary)
        if (needsPermission) {
            Button(onClick = requestPermission) { Text("Allow notifications") }
        } else if (!hasPermission) {
            Text("Notifications are turned off in phone settings.", color = deskColors.error)
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(activity.wakeStatus(notifyState.enabled), Modifier.weight(1f), color = Color.White)
            Switch(
                checked = notifyState.enabled,
                enabled = !busy,
                onCheckedChange = onToggle,
            )
        }
        Button(enabled = !busy, onClick = onTest) { Text("Send me a test") }
    }
}

fun Activity.startWakeSetup(
    app: DeskApp,
    onMessage: (String) -> Unit,
) {
    val distributors = UnifiedPush.getDistributors(this)
    when (distributors.size) {
        0 -> {
            onMessage("No app for wake-ups: install ntfy.")
        }

        1 -> {
            app.enableWake(distributors.single())
        }

        else -> {
            UnifiedPush.tryUseDefaultDistributor(this) { found ->
                if (found) {
                    app.enableWake()
                } else {
                    pickDistributor(distributors) { chosen -> app.enableWake(chosen) }
                }
            }
        }
    }
}

private fun Activity.pickDistributor(
    distributors: List<String>,
    onPick: (String) -> Unit,
) {
    val labels = distributors.map { distributorLabel(it) }.toTypedArray()
    AlertDialog
        .Builder(this)
        .setTitle("Choose a wake-up app")
        .setItems(labels) { _, which -> onPick(distributors[which]) }
        .setNegativeButton("Cancel", null)
        .show()
}
