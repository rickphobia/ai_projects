package com.rickphobia.deskwidget

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import kotlinx.coroutines.launch
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.PushService
import org.unifiedpush.android.connector.UnifiedPush
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage

private const val NTFY_PACKAGE = "io.heckel.ntfy"
private const val FOR_DISTRIBUTOR = "Desk"

/** Receives UnifiedPush events. Message payloads are always ignored, even when undecrypted. */
class DeskPushService : PushService() {
    override fun onMessage(
        message: PushMessage,
        instance: String,
    ) {
        applicationContext.deskApp.wakeRefresh()
    }

    override fun onNewEndpoint(
        endpoint: PushEndpoint,
        instance: String,
    ) {
        val app = applicationContext.deskApp
        app.background.launch { app.onNewWakeEndpoint(endpoint.url) }
    }

    override fun onRegistrationFailed(
        reason: FailedReason,
        instance: String,
    ) {
        Log.w(TAG, "Wake registration failed: ${reason.name}")
    }

    override fun onUnregistered(instance: String) {
        val app = applicationContext.deskApp
        app.background.launch { app.onWakeUnregistered() }
    }
}

fun Context.distributorLabel(pkg: String): String {
    if (pkg == NTFY_PACKAGE) return "ntfy"
    return try {
        val info = packageManager.getApplicationInfo(pkg, 0)
        packageManager.getApplicationLabel(info).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        pkg
    }
}

fun Context.wakeStatus(enabled: Boolean): String {
    val ack = UnifiedPush.getAckDistributor(this) ?: UnifiedPush.getSavedDistributor(this)
    val installed = UnifiedPush.getDistributors(this)
    return when {
        ack == null && installed.isEmpty() -> "Wake-ups: no app for it: install ntfy"
        !enabled -> "Wake-ups: off"
        ack != null -> "Wake-ups: through ${distributorLabel(ack)}"
        else -> "Wake-ups: through ${distributorLabel(installed.first())}"
    }
}

fun DeskApp.enableWake(distributor: String? = null) {
    background.launch {
        if (distributor != null) UnifiedPush.saveDistributor(this@enableWake, distributor)
        notify.update { it.copy(enabled = true, firstLoad = true) }
        UnifiedPush.register(this@enableWake, messageForDistributor = FOR_DISTRIBUTOR)
        if (store.state.phone != null) wakeRefresh()
    }
}

fun DeskApp.disableWake() {
    val phone = store.state.phone
    if (phone != null && (notify.state.endpoint != null || notify.state.enabled)) {
        door.ask(wakeCall(""), phone)
    }
    try {
        UnifiedPush.unregister(this)
        UnifiedPush.removeDistributor(this)
    } catch (error: RuntimeException) {
        Log.w(TAG, "Wake unregister failed: ${error.javaClass.simpleName}")
    }
    clearAllNotifications()
    notify.update {
        it.copy(
            enabled = false,
            endpoint = null,
            firstLoad = false,
            activeNeeds = emptySet(),
            activeNews = emptySet(),
        )
    }
}

private fun DeskApp.onNewWakeEndpoint(endpoint: String) {
    val phone = store.state.phone ?: return
    if (!notify.state.enabled) return
    val reply = door.ask(wakeCall(endpoint), phone)
    if (reply.error == null) {
        notify.update { it.copy(endpoint = endpoint) }
    }
}

private fun DeskApp.onWakeUnregistered() {
    val phone = store.state.phone
    if (phone != null && notify.state.endpoint != null) {
        door.ask(wakeCall(""), phone)
    }
    clearAllNotifications()
    notify.update {
        it.copy(
            endpoint = null,
            enabled = false,
            firstLoad = false,
            activeNeeds = emptySet(),
            activeNews = emptySet(),
        )
    }
}
