package com.rickphobia.deskwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationsTest {
    private fun need(
        id: String,
        ring: Boolean = true,
        state: String = "",
        error: String = "",
        options: List<String> = listOf("Yes", "No"),
    ) = Need(
        id = id,
        ai = "Codex",
        title = "Title $id",
        card = "OR-1",
        questions = listOf(NeedQuestion("Question $id", options.map { NeedOption(it) }, many = false)),
        can = "answer",
        state = state,
        error = error,
        ring = ring,
    )

    @Test
    fun buttonSelectionForOneTwoThreeAndFourOptions() {
        val one = chooseButtons(NeedQuestion("Q", listOf(NeedOption("OK")), many = false))
        assertEquals(listOf(NotifyButton("OK", 0)), one)

        val two = chooseButtons(NeedQuestion("Q", listOf(NeedOption("Yes"), NeedOption("No")), many = false))
        assertEquals(listOf(NotifyButton("Yes", 0), NotifyButton("No", 1)), two)

        val twoWithExplain =
            chooseButtons(NeedQuestion("Q", listOf(NeedOption("Explain simpler"), NeedOption("Yes")), many = false))
        assertEquals(listOf(NotifyButton("Explain simpler", 0), NotifyButton("Yes", 1)), twoWithExplain)

        val threeEnd =
            chooseButtons(
                NeedQuestion("Q", listOf(NeedOption("Yes"), NeedOption("No"), NeedOption("Explain simpler")), false),
            )
        assertEquals(listOf(NotifyButton("Yes", 0), NotifyButton("No", 1)), threeEnd)

        val threeStart =
            chooseButtons(
                NeedQuestion("Q", listOf(NeedOption("Explain simpler"), NeedOption("Yes"), NeedOption("No")), false),
            )
        assertEquals(listOf(NotifyButton("Yes", 1), NotifyButton("No", 2)), threeStart)

        val threeMiddle =
            chooseButtons(
                NeedQuestion("Q", listOf(NeedOption("Yes"), NeedOption("explain simpler"), NeedOption("No")), false),
            )
        assertEquals(listOf(NotifyButton("Yes", 0), NotifyButton("No", 2)), threeMiddle)

        val four =
            chooseButtons(
                NeedQuestion(
                    "Q",
                    listOf(NeedOption("A"), NeedOption("B"), NeedOption("C"), NeedOption("D")),
                    many = false,
                ),
            )
        assertTrue(four.isEmpty())

        val many = chooseButtons(NeedQuestion("Q", listOf(NeedOption("A"), NeedOption("B")), many = true))
        assertTrue(many.isEmpty())
    }

    @Test
    fun diffCoversFirstLoadNewAnsweredAsleepAndRestart() {
        val n1 = need("aaa1")
        val n2 = need("aaa2", ring = false)
        val n3 = need("aaa3", state = "sending")
        val n4 = need("aaa4", state = "failed")
        val oldNews = News(id = "news1", at = 1, title = "Old news", text = "Body", ring = false)
        val ringNews = News(id = "news2", at = 2, title = "Now news", text = "Urgent", ring = true)

        // First load after switching on: shows open ring questions ("" or "failed"), suppresses old news.
        val first =
            diffNotifications(
                Answer(asleep = false, rows = listOf(n1, n2, n3, n4), news = listOf(oldNews)),
                NotifyState(enabled = true, firstLoad = true),
            )
        assertEquals(listOf("aaa1", "aaa4"), first.show.map { it.id })
        assertTrue(first.show.all { it.channel == NotifyChannel.NEEDS })
        assertTrue(first.cancel.isEmpty())

        // Simulate restart: serialize and restore NotifyState. Same data notifies nothing new.
        val afterRestart = json.decodeFromString<NotifyState>(json.encodeToString(first.state))
        val second =
            diffNotifications(
                Answer(asleep = false, rows = listOf(n1, n2, n3, n4), news = listOf(oldNews)),
                afterRestart,
            )
        assertTrue(second.show.isEmpty())
        assertTrue(second.cancel.isEmpty())

        // n1 answered elsewhere (gone), n4 now sending, ringNews arrives -> cancel n1 & n4, show ringNews on NOW.
        val third =
            diffNotifications(
                Answer(
                    asleep = false,
                    rows = listOf(n2, n3, n4.copy(state = "sending")),
                    news = listOf(oldNews, ringNews),
                ),
                second.state,
            )
        assertEquals(listOf("news2"), third.show.map { it.id })
        assertEquals(NotifyChannel.NOW, third.show.single().channel)
        assertEquals(setOf("aaa1", "aaa4"), third.cancel.map { it.id }.toSet())

        // Asleep then up: new question and news arriving while asleep wait until awake.
        val n5 = need("aaa5")
        val freshNews = News(id = "news3", at = 3, title = "Fresh", text = "Hi", ring = false)
        val asleep =
            diffNotifications(
                Answer(asleep = true, rows = listOf(n5), news = listOf(freshNews)),
                third.state,
            )
        assertTrue(asleep.show.isEmpty())
        assertTrue(asleep.state.seenNeeds.none { it == "aaa5" })
        assertTrue(asleep.state.seenNews.none { it == "news3" })

        val awake =
            diffNotifications(
                Answer(asleep = false, rows = listOf(n5), news = listOf(freshNews)),
                asleep.state,
            )
        assertEquals(listOf("aaa5", "news3"), awake.show.map { it.id })
        assertEquals(NotifyChannel.NEEDS, awake.show[0].channel)
        assertEquals(NotifyChannel.NEWS, awake.show[1].channel)
    }

    @Test
    fun prunedIdsNotifyAgainIfReusedAfterGoingAway() {
        val n1 = need("bbb1")
        val shown = diffNotifications(Answer(asleep = false, rows = listOf(n1)), NotifyState(enabled = true))
        assertEquals(listOf("bbb1"), shown.show.map { it.id })
        val gone = diffNotifications(Answer(asleep = false, rows = emptyList()), shown.state)
        assertEquals(listOf("bbb1"), gone.cancel.map { it.id })
        assertTrue(gone.state.seenNeeds.isEmpty())
    }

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
    fun shouldRestoreNotificationCoversEveryRowState() {
        val empty = need("r1", state = "")
        val failedSeen = need("r2", state = "failed", error = "Old error.")
        val failedNew = need("r3", state = "failed", error = "New error.")
        val unsure = need("r4", state = "unsure", error = "Unclear.")
        val sending = need("r5", state = "sending")

        assertTrue(shouldRestoreNotification(null, afterRead = true))
        assertTrue(shouldRestoreNotification(empty, afterRead = true))
        assertTrue(shouldRestoreNotification(failedSeen, afterRead = true))
        assertTrue(shouldRestoreNotification(failedNew, afterRead = true))
        assertTrue(shouldRestoreNotification(unsure, afterRead = true))
        assertFalse(shouldRestoreNotification(sending, afterRead = true))
        assertTrue(shouldRestoreNotification(sending, afterRead = false))

        // After restoring, sync still announces a NEW problem while keeping a seen one quiet.
        val before =
            NotifyState(
                enabled = true,
                seenNeeds = setOf("r2", "r3"),
                seenProblemStates = mapOf("r2" to "failed"),
                activeNeeds = setOf("r2", "r3"),
            )
        val after = diffNotifications(Answer(asleep = false, rows = listOf(failedSeen, failedNew)), before)
        assertEquals(listOf("r3"), after.show.map { it.id })
        assertEquals("New error.", after.show.single().bigText)
    }

    @Test
    fun restoredNotificationKeepsButtonsOnlyWhenNotUnsure() {
        val open = need("ddd1", state = "")
        val restored = restoredNotification(open, "Another change is still on its way. Try again.")
        assertEquals("Another change is still on its way. Try again.", restored.text)
        assertEquals(2, restored.buttons.size)
        assertTrue(restored.showOpenButton)

        val unsure = open.copy(state = "unsure")
        val restoredUnsure = restoredNotification(unsure, "Unclear.")
        assertEquals("Unclear.", restoredUnsure.text)
        assertTrue(restoredUnsure.buttons.isEmpty())
        assertTrue(restoredUnsure.showOpenButton)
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
}
