package com.rickphobia.deskwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun need(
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

class NotificationsTest {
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
}
