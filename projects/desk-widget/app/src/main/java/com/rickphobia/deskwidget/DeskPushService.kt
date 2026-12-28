package com.rickphobia.deskwidget

import android.util.Log
import kotlinx.coroutines.launch
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.PushService
import org.unifiedpush.android.connector.UnifiedPush
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage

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
        val app = applicationContext.deskApp
        app.background.launch { app.notify.update { it.wakeFailed() } }
    }

    override fun onUnregistered(instance: String) {
        val app = applicationContext.deskApp
        app.background.launch { app.onWakeUnregistered() }
    }
}

fun DeskApp.enableWake(distributor: String? = null) {
    background.launch {
        if (distributor != null) UnifiedPush.saveDistributor(this@enableWake, distributor)
        notify.update { it.wakeOn() }
        schedule()
        UnifiedPush.register(this@enableWake, messageForDistributor = FOR_DISTRIBUTOR)
        if (store.state.phone != null) wakeRefresh()
    }
}

fun DeskApp.disableWake() {
    notify.update { it.wakeOff() }
    schedule()
    syncWakeEndpoint()
    UnifiedPush.unregister(this)
    UnifiedPush.removeDistributor(this)
    clearAllNotifications()
}

/** Sends any unsent wake endpoint (or "" when switching off) to the door until it accepts it. */
fun DeskApp.syncWakeEndpoint(): Boolean {
    val phone = store.state.phone
    val target = endpointToSend(notify.state)
    if (phone == null || target == null) return false
    val reply = door.ask(wakeCall(target), phone)
    val ok = reply.error == null
    if (ok) notify.update { it.endpointAcked(target, ok = true) }
    return ok
}

private fun DeskApp.onNewWakeEndpoint(endpoint: String) {
    notify.update { it.withEndpoint(endpoint) }
    syncWakeEndpoint()
}

private fun DeskApp.onWakeUnregistered() {
    notify.update { it.wakeOff() }
    schedule()
    syncWakeEndpoint()
    clearAllNotifications()
}
