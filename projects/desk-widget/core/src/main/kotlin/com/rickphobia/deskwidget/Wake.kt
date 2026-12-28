package com.rickphobia.deskwidget

fun wakeCall(endpoint: String): Call = Call("wake", mapOf("endpoint" to endpoint))

fun testCall(): Call = Call("test", emptyMap())

/** Moves wake state to enabled while clearing stale notification history, pending off-signal, or failure. */
fun NotifyState.wakeOn(): NotifyState =
    copy(
        enabled = true,
        endpoint = null,
        endpointSent = false,
        registrationFailed = false,
        seenNeeds = emptySet(),
        seenProblemStates = emptyMap(),
        activeNeeds = emptySet(),
        activeNews = emptySet(),
        firstLoad = true,
    )

/** Marks wake-ups off. Keeps an empty endpoint pending when the desk may have a previous address. */
fun NotifyState.wakeOff(): NotifyState {
    val needClear = endpoint != null && (endpoint.isNotEmpty() || !endpointSent)
    return copy(
        enabled = false,
        endpoint = if (needClear) "" else null,
        endpointSent = false,
        registrationFailed = false,
        firstLoad = false,
        activeNeeds = emptySet(),
        activeNews = emptySet(),
    )
}

/** Records a new distributor endpoint while wake-ups are enabled, keeping it pending until the door accepts it. */
fun NotifyState.withEndpoint(url: String): NotifyState =
    if (!enabled) {
        this
    } else {
        copy(
            endpoint = url,
            endpointSent = url == endpoint && endpointSent,
            registrationFailed = false,
        )
    }

/** Marks [sent] as accepted by the door only if it is still the current pending endpoint. */
fun NotifyState.endpointAcked(
    sent: String,
    ok: Boolean,
): NotifyState =
    when {
        !ok || endpoint != sent -> this
        sent.isEmpty() -> copy(endpoint = null, endpointSent = false)
        else -> copy(endpointSent = true)
    }

/** Marks distributor registration as refused so Settings prompts the owner to switch off and on. */
fun NotifyState.wakeFailed(): NotifyState = copy(registrationFailed = true)

/** Returns the wake endpoint (or "" when switching off) that still needs to be sent to the door, or null. */
fun endpointToSend(state: NotifyState): String? {
    val current = state.endpoint ?: return null
    return current.takeUnless { state.endpointSent }
}

/** Returns the wake-up status line shown in Settings. */
fun wakeStatusLabel(
    hasDistributor: Boolean,
    distributorName: String,
    state: NotifyState,
): String =
    when {
        !hasDistributor -> "Wake-ups: no app for it: install ntfy"
        state.registrationFailed -> "Wake-ups: $distributorName refused, switch off and on"
        !state.enabled -> "Wake-ups: off"
        state.endpoint.isNullOrEmpty() -> "Wake-ups: waiting for $distributorName"
        !state.endpointSent -> "Wake-ups: not told to the desk yet"
        else -> "Wake-ups: through $distributorName"
    }

/** Returns why "Send me a test" cannot send right now, or null when wake-ups are ready. */
fun wakeTestBlocker(state: NotifyState): String? =
    when {
        !state.enabled -> "Switch on wake-ups first."
        state.registrationFailed -> "Wake-ups failed. Switch them off and on first."
        state.endpoint.isNullOrEmpty() -> "Waiting for the wake-up app's address."
        !state.endpointSent -> "The desk hasn't got the wake-up address yet."
        else -> null
    }
