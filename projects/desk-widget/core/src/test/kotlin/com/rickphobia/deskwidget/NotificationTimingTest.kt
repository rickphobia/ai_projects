package com.rickphobia.deskwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationTimingTest {
    @Test
    fun failedNotifiesOnceMoreEvenWithoutRingAndRetryRenotifies() {
        val open = need("ccc1", ring = true, state = "")
        val first = diffNotifications(Answer(asleep = false, rows = listOf(open)), NotifyState(enabled = true))
        assertEquals(listOf("ccc1"), first.show.map { it.id })
        assertEquals(
            2,
            first.show
                .single()
                .buttons.size,
        )

        // Delivery in progress cancels open notification.
        val sending = open.copy(state = "sending", ring = false)
        val mid = diffNotifications(Answer(asleep = false, rows = listOf(sending)), first.state)
        assertEquals(listOf("ccc1"), mid.cancel.map { it.id })

        // Fails with ring = false: notifies ONCE more with error as big text and buttons kept.
        val failed = open.copy(state = "failed", ring = false, error = "Chat closed.")
        val fail1 = diffNotifications(Answer(asleep = false, rows = listOf(failed)), mid.state)
        assertEquals(listOf("ccc1"), fail1.show.map { it.id })
        assertEquals("OR-1 · failed", fail1.show.single().text)
        assertEquals("Chat closed.", fail1.show.single().bigText)
        assertEquals(
            2,
            fail1.show
                .single()
                .buttons.size,
        )
        assertTrue(fail1.show.single().showOpenButton)

        // Same failed row on next load does not notify again.
        val afterRestart = json.decodeFromString<NotifyState>(json.encodeToString(fail1.state))
        val repeat = diffNotifications(Answer(asleep = false, rows = listOf(failed)), afterRestart)
        assertTrue(repeat.show.isEmpty())
        assertTrue(repeat.cancel.isEmpty())

        // While asleep, problem stays recorded (no duplicate alert on wake).
        val asleepSame = diffNotifications(Answer(asleep = true, rows = listOf(failed)), repeat.state)
        assertTrue(asleepSame.show.isEmpty())
        val awakeSame = diffNotifications(Answer(asleep = false, rows = listOf(failed)), asleepSame.state)
        assertTrue(awakeSame.show.isEmpty())

        // Answered again -> sending -> fails again -> notifies ONCE more again.
        val retry = diffNotifications(Answer(asleep = false, rows = listOf(sending)), awakeSame.state)
        val fail2 =
            diffNotifications(
                Answer(asleep = false, rows = listOf(failed.copy(error = "Still closed."))),
                retry.state,
            )
        assertEquals(listOf("ccc1"), fail2.show.map { it.id })
        assertEquals("Still closed.", fail2.show.single().bigText)
    }

    @Test
    fun unsureNotifiesWithOpenOnlyAndWaitsWhileAsleep() {
        val failedState =
            NotifyState(
                enabled = true,
                seenNeeds = setOf("ccc1"),
                seenProblemStates = mapOf("ccc1" to "failed"),
                activeNeeds = setOf("ccc1"),
            )
        // Unsure row notifies with no answer buttons and only Open.
        val unsure = need("ccc1", ring = false, state = "unsure", error = "Unclear delivery.")
        val unsureDiff = diffNotifications(Answer(asleep = false, rows = listOf(unsure)), failedState)
        assertEquals(listOf("ccc1"), unsureDiff.show.map { it.id })
        assertEquals("OR-1 · unsure", unsureDiff.show.single().text)
        assertEquals("Unclear delivery.", unsureDiff.show.single().bigText)
        assertTrue(
            unsureDiff.show
                .single()
                .buttons
                .isEmpty(),
        )
        assertTrue(unsureDiff.show.single().showOpenButton)

        // New unsure row arriving while asleep waits until awake.
        val u2 = need("ccc2", ring = false, state = "unsure", error = "Timed out.")
        val u2Asleep = diffNotifications(Answer(asleep = true, rows = listOf(u2)), NotifyState(enabled = true))
        assertTrue(u2Asleep.show.isEmpty())
        val u2Awake = diffNotifications(Answer(asleep = false, rows = listOf(u2)), u2Asleep.state)
        assertEquals(listOf("ccc2"), u2Awake.show.map { it.id })
        assertTrue(
            u2Awake.show
                .single()
                .buttons
                .isEmpty(),
        )
        assertTrue(u2Awake.show.single().showOpenButton)
    }

    @Test
    fun sleepWithRingFalseKeepsShownOpenNotificationUntilSending() {
        val open = need("sleep1", ring = true, state = "")
        val shown = diffNotifications(Answer(asleep = false, rows = listOf(open)), NotifyState(enabled = true))
        assertEquals(listOf("sleep1"), shown.show.map { it.id })
        assertTrue(shown.cancel.isEmpty())

        val asleep =
            diffNotifications(
                Answer(asleep = true, rows = listOf(open.copy(ring = false))),
                shown.state,
            )
        assertTrue(asleep.cancel.isEmpty())
        assertTrue(asleep.show.isEmpty())
        assertEquals(setOf("sleep1"), asleep.state.activeNeeds)

        val awake =
            diffNotifications(
                Answer(asleep = false, rows = listOf(open)),
                asleep.state,
            )
        assertTrue(awake.cancel.isEmpty())
        assertTrue(awake.show.isEmpty())
        assertEquals(setOf("sleep1"), awake.state.activeNeeds)

        val sending =
            diffNotifications(
                Answer(asleep = false, rows = listOf(open.copy(state = "sending", ring = false))),
                awake.state,
            )
        assertEquals(listOf("sleep1"), sending.cancel.map { it.id })
        assertTrue(sending.show.isEmpty())
        assertTrue(sending.state.activeNeeds.isEmpty())
    }

    @Test
    fun awakeRowWithRingFalseShowsOnceWhenRingTurnsTrue() {
        val quiet = need("ring1", ring = false, state = "")
        val first = diffNotifications(Answer(asleep = false, rows = listOf(quiet)), NotifyState(enabled = true))
        assertTrue(first.show.isEmpty())
        assertTrue(first.cancel.isEmpty())

        val ringing = diffNotifications(Answer(asleep = false, rows = listOf(quiet.copy(ring = true))), first.state)
        assertEquals(listOf("ring1"), ringing.show.map { it.id })
        assertTrue(ringing.cancel.isEmpty())

        val again = diffNotifications(Answer(asleep = false, rows = listOf(quiet.copy(ring = true))), ringing.state)
        assertTrue(again.show.isEmpty())
        assertTrue(again.cancel.isEmpty())
    }

    @Test
    fun switchingOffAndOnShowsOpenAndFailedOnceAndKeepsOldNewsSilent() {
        val open = need("re1", ring = true, state = "")
        val failed = need("re2", ring = false, state = "failed", error = "Chat closed.")
        val oldNews = News(id = "old1", at = 1, title = "Old", text = "Body", ring = false)
        val feed = Answer(asleep = false, rows = listOf(open, failed), news = listOf(oldNews))

        val first = diffNotifications(feed, NotifyState().wakeOn())
        assertEquals(listOf("re1", "re2"), first.show.map { it.id })

        val off = first.state.wakeOff()
        assertTrue(off.activeNeeds.isEmpty())
        assertTrue(off.activeNews.isEmpty())

        val onAgain = off.wakeOn()
        assertTrue(onAgain.seenNeeds.isEmpty())
        assertTrue(onAgain.seenProblemStates.isEmpty())
        assertTrue(onAgain.activeNeeds.isEmpty())
        assertTrue(onAgain.activeNews.isEmpty())

        val reshow = diffNotifications(feed, onAgain)
        assertEquals(listOf("re1", "re2"), reshow.show.map { it.id })
        assertTrue(reshow.cancel.isEmpty())

        val next = diffNotifications(feed, reshow.state)
        assertTrue(next.show.isEmpty())
        assertTrue(next.cancel.isEmpty())

        val gone = diffNotifications(Answer(asleep = false, rows = emptyList(), news = listOf(oldNews)), next.state)
        assertTrue(gone.show.isEmpty())
        assertEquals(setOf("re1", "re2"), gone.cancel.map { it.id }.toSet())
    }
}
