package com.rickphobia.deskwidget

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.unifiedpush.android.connector.UnifiedPush

private const val NTFY_PACKAGE = "io.heckel.ntfy"

fun Context.distributorLabel(pkg: String): String {
    if (pkg == NTFY_PACKAGE) return "ntfy"
    return try {
        val info = packageManager.getApplicationInfo(pkg, 0)
        packageManager.getApplicationLabel(info).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        pkg
    }
}

fun Context.wakeStatus(state: NotifyState): String {
    val ack = UnifiedPush.getAckDistributor(this) ?: UnifiedPush.getSavedDistributor(this)
    val installed = UnifiedPush.getDistributors(this)
    val pkg = ack ?: installed.firstOrNull()
    val label = pkg?.let(::distributorLabel) ?: "ntfy"
    return wakeStatusLabel(pkg != null, label, state)
}

private fun Activity.needsNotificationPermission(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

@Composable
fun NotificationsSection(
    activity: Activity,
    busy: Boolean,
    onMessage: (String) -> Unit,
    onToggle: (Boolean) -> Unit,
    onTest: () -> Unit,
) {
    val notifyState by activity.deskApp.notify.states
        .collectAsStateWithLifecycle()
    var hasPermission by remember(activity) { mutableStateOf(activity.canPostNotifications()) }
    var needsPermission by remember(activity) { mutableStateOf(activity.needsNotificationPermission()) }
    val refresh = {
        hasPermission = activity.canPostNotifications()
        needsPermission = activity.needsNotificationPermission()
    }
    val permissionAsk =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            refresh()
            if (granted) {
                activity.deskApp.background.launch { activity.deskApp.syncNotifications() }
            } else {
                onMessage("Allow notifications in phone settings to see alerts.")
            }
        }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Notifications", style = MaterialTheme.typography.titleMedium, color = deskColors.primary)
        if (needsPermission) {
            Button(onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permissionAsk.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }) { Text("Allow notifications") }
        } else if (!hasPermission) {
            Text("Notifications are turned off in phone settings.", color = deskColors.error)
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(activity.wakeStatus(notifyState), Modifier.weight(1f), color = Color.White)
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
