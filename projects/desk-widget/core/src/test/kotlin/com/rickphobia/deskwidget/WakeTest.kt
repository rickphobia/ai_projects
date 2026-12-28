package com.rickphobia.deskwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WakeTest {
    @Test
    fun endpointPersistsAcrossFailuresAndClearsOnceDoorTakesIt() {
        val initial = NotifyState().wakeOn()
        assertNull(endpointToSend(initial))
        assertEquals(
            "Wake-ups: waiting for ntfy",
            wakeStatusLabel(hasDistributor = true, distributorName = "ntfy", state = initial),
        )

        val received = initial.withEndpoint("https://push.invalid/a")
        assertEquals("https://push.invalid/a", endpointToSend(received))
        assertEquals(
            "Wake-ups: not told to the desk yet",
            wakeStatusLabel(hasDistributor = true, distributorName = "ntfy", state = received),
        )

        // Door unreachable or 404 keeps endpoint unsent for next retry.
        val failed = received.endpointAcked("https://push.invalid/a", ok = false)
        assertEquals("https://push.invalid/a", endpointToSend(failed))

        // Door takes a stale URL while a newer one arrived: newer one stays unsent.
        val newer = received.withEndpoint("https://push.invalid/b")
        val staleAck = newer.endpointAcked("https://push.invalid/a", ok = true)
        assertEquals("https://push.invalid/b", endpointToSend(staleAck))

        // Door accepts the current endpoint.
        val sent = staleAck.endpointAcked("https://push.invalid/b", ok = true)
        assertNull(endpointToSend(sent))
        assertEquals(
            "Wake-ups: through ntfy",
            wakeStatusLabel(hasDistributor = true, distributorName = "ntfy", state = sent),
        )
    }

    @Test
    fun switchingOffWhileDoorUnreachableRetriesEmptyEndpoint() {
        val active =
            NotifyState()
                .wakeOn()
                .withEndpoint("https://push.invalid/a")
                .endpointAcked("https://push.invalid/a", ok = true)
        val off = active.wakeOff()
        assertEquals("", endpointToSend(off))
        assertEquals(
            "Wake-ups: off",
            wakeStatusLabel(hasDistributor = true, distributorName = "ntfy", state = off),
        )

        val stillUnsent = off.endpointAcked("", ok = false)
        assertEquals("", endpointToSend(stillUnsent))

        val cleared = stillUnsent.endpointAcked("", ok = true)
        assertNull(endpointToSend(cleared))

        // Turning off before any endpoint ever arrived needs no empty wake call.
        assertNull(endpointToSend(NotifyState().wakeOn().wakeOff()))
    }

    @Test
    fun statusLabelsAndTestBlockerCoverEveryState() {
        assertEquals(
            "Wake-ups: no app for it: install ntfy",
            wakeStatusLabel(hasDistributor = false, distributorName = "ntfy", state = NotifyState()),
        )
        val failed = NotifyState().wakeOn().wakeFailed()
        assertEquals(
            "Wake-ups: ntfy refused, switch off and on",
            wakeStatusLabel(hasDistributor = true, distributorName = "ntfy", state = failed),
        )
        assertEquals("Switch on wake-ups first.", wakeTestBlocker(NotifyState()))
        assertEquals("Wake-ups failed. Switch them off and on first.", wakeTestBlocker(failed))
        val waiting = NotifyState().wakeOn()
        assertEquals("Waiting for the wake-up app's address.", wakeTestBlocker(waiting))
        val unsent = waiting.withEndpoint("https://push.invalid/a")
        assertEquals("The desk hasn't got the wake-up address yet.", wakeTestBlocker(unsent))
        val ready = unsent.endpointAcked("https://push.invalid/a", ok = true)
        assertNull(wakeTestBlocker(ready))
    }
}
