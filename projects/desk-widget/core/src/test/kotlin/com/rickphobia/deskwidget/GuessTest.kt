package com.rickphobia.deskwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GuessTest {
    private val desk =
        Answer(
            id = "C1",
            cards = listOf(Card("C1", label = "extra", late = true), Card("C2"), Card("C3")),
            choices = listOf(Choice("importance", "Importance", listOf(Option(value = "open", dot = "#112233")))),
            auto = Auto(true, "normal", listOf(Option(value = "normal", on = true), Option(value = "off", on = false))),
            sleep = Sleep(false, times = listOf(Wake("08:00"), Wake("09:00")), pause = Pause(false, true)),
            chats = listOf(Option("a", on = true), Option("b", on = true)),
            accounts =
                listOf(
                    Account("one", plan = "codex", kept = Kept(five = 5, week = 10)),
                    Account("one", plan = "gemini", kept = Kept(week = 30)),
                    Account("two", plan = "gemini", use = Use(true, "all helpers")),
                ),
            usage =
                Usage(
                    presets = listOf(Option(value = "normal", on = true), Option(value = "all", on = false)),
                    keep = listOf(PlanKeep("codex", numbers = listOf(KeepNumber(WEEK, 10), KeepNumber(FIVE, 5)))),
                    accounts =
                        listOf(
                            PlanUse("codex:one", used = true, up = false, keepPlan = "codex"),
                            PlanUse("one", used = true, up = false, keepPlan = "one"),
                            PlanUse("helpers", used = true),
                        ),
                ),
            roles =
                Roles(
                    touched = false,
                    rows = listOf(Role("build", ais = listOf(Ai("x"), Ai("y")), more = listOf(Ai("z")))),
                ),
        )

    @Test
    fun aCardsLabelAndDate() {
        val label = desk.guess(Change.Label("C1", "open"))
        assertEquals("open", label.cards[0].label)
        assertEquals("#112233", label.cards[0].dot)
        assertEquals("open", label.label)
        assertEquals("", desk.guess(Change.Label("C1", "none")).cards[0].label)
        val due = desk.guess(Change.Due("C1", "2026-12-31"))
        assertEquals("due Thu 31 Dec", due.cards[0].due)
        assertEquals("2026-12-31", due.due)
        assertFalse(due.cards[0].late)
        assertEquals("", desk.guess(Change.Due("C1", "none")).cards[0].due)
        assertNull(desk.guess(Change.Label("C2", "open")).label)
    }

    @Test
    fun aCardsPlace() {
        fun ids(change: Change) = desk.guess(change).cards.map { it.id }
        assertEquals(listOf("C3", "C1", "C2"), ids(Change.Move("C3", "C1", true)))
        assertEquals(listOf("C2", "C1", "C3"), ids(Change.Move("C1", "C2", false)))
        assertEquals(listOf("C1", "C2", "C3"), ids(Change.Move("C1", "C9", false)))
        assertEquals(listOf("C1", "C2", "C3"), ids(Change.Move("C9", "C1", false)))
    }

    @Test
    fun autoSleepAndChats() {
        val off = desk.guess(Change.Level("off")).auto
        assertEquals(false, off.on)
        assertEquals(listOf(false, true), off.levels.map { it.on })
        val asleep = desk.guess(Change.Asleep("09:00", true)).sleep
        assertEquals(true, asleep.on)
        assertEquals(listOf(false, true), asleep.times.map { it.on })
        assertEquals(true, asleep.pause.on)
        assertEquals(false, desk.guess(Change.Awake).sleep.on)
        assertEquals(listOf(true, false), desk.guess(Change.Switch("b", false)).chats?.map { it.on })
    }

    @Test
    fun usageTouchesOnlyTheRightAccount() {
        val all = desk.guess(Change.UseAll(listOf("one"), 1, null)).usage
        assertEquals(listOf(false, true), all.presets.map { it.on })
        assertEquals(listOf(false, true, false), all.accounts.map { it.up })
        val kept = desk.guess(Change.Keep("codex", WEEK, 15))
        assertEquals(listOf(15, 30, null), kept.accounts.map { it.kept.week })
        assertEquals(
            listOf(15, 5),
            kept.usage.keep[0]
                .numbers
                .map { it.value },
        )
        assertEquals(
            25,
            desk
                .guess(Change.Keep("codex", FIVE, 25))
                .accounts[0]
                .kept.five,
        )
        val used = desk.guess(Change.Used("helpers", false))
        assertEquals(listOf(null, null, false), used.accounts.map { it.use.on })
        assertEquals(listOf(true, true, false), used.usage.accounts.map { it.used })
    }

    @Test
    fun whoDoesAJob() {
        val row = desk.guess(Change.Order("build", listOf("z", "x", "y"))).roles.rows[0]
        assertEquals(listOf("z", "x", "y"), row.ais.map { it.ai })
        assertTrue(row.more.isEmpty())
        val effort = desk.guess(Change.Effort("build", "y", "high")).roles
        assertEquals(listOf(null, "high"), effort.rows[0].ais.map { it.effort })
        assertEquals(true, effort.touched)
    }

    @Test
    fun noGuessWhereNothingIsKnown() {
        for (change in listOf(
            null,
            Change.Idea("a", null, null),
            Change.Reset("one"),
        )) {
            assertSame(desk, desk.guess(change))
        }
        val all =
            listOf(
                Change.Defaults,
                Change.Awake,
                Change.Preset("week"),
                Change.Keep("a", WEEK, 1),
                Change.Switch("a", true),
            )
        for (change in all) Answer().guess(change)
    }

    @Test
    fun theDesksAnswerReplacesTheGuessAndARefusalLeavesTheOldOne() {
        val state = State(phone = "p", tasks = Snapshot(desk, 1), desk = Snapshot(desk, 1))
        val change = Change.Preset("all")
        assertEquals(
            listOf(false, true),
            state.tasks.answer
                ?.guess(change)
                ?.usage
                ?.presets
                ?.map { it.on },
        )
        assertEquals("the stored answer has no guess", desk, state.tasks.answer)
        val answer = Answer(total = "3 tasks", usage = Usage(words = "new"), auto = Auto(words = "x"))
        val next = state.changed(change, answer, 9)
        assertEquals(Snapshot(answer, 9, attempted = 9), next.tasks)
        assertEquals(
            "new",
            next.desk.answer
                ?.usage
                ?.words,
        )
        assertEquals(desk.auto, next.desk.answer?.auto)
        assertEquals("its other numbers weren't read again", 1L, next.desk.loaded)
        val chats = listOf(Option("a", on = false))
        val switched = state.changed(Change.Switch("a", false), Answer(servers = chats), 9)
        assertEquals(chats, switched.desk.answer?.chats)
        assertEquals(state.tasks, switched.tasks)
        assertEquals(state.desk, state.changed(Change.Reset("one"), Answer(text = "Done"), 9).desk)
        assertNull(State().changed(change, answer, 9).desk.answer)
    }

    @Test
    fun anAccountKeepsItsNewNumbersUntilItIsReadAgain() {
        val usage = Usage(keep = listOf(PlanKeep("lake", numbers = listOf(KeepNumber(WEEK, 10)))))
        val account = Account(id = "lake", plan = "lake", kept = Kept(week = 10), use = Use(on = true))
        val state = State(desk = Snapshot(Answer(usage = usage, accounts = listOf(account)), 1))
        val answered = usage.copy(words = "new", accounts = listOf(PlanUse("lake", used = true)))
        val kept = state.changed(Change.Keep("lake", WEEK, 15), Answer(usage = answered), 9)
        val shown = checkNotNull(kept.desk.answer)
        val line = shown.accounts.single()
        assertEquals(15, line.kept.week)
        assertEquals("the desk's own words win", answered, shown.usage)
        val used = State(desk = Snapshot(Answer(usage = answered, accounts = listOf(account)), 1))
        val off = used.changed(Change.Used("lake", false), Answer(usage = answered), 9)
        val after = checkNotNull(off.desk.answer)
        assertEquals(listOf(false), after.accounts.map { it.use.on })
    }

    @Test
    fun aLoadFromBeforeAChangeIsDoneAgain() {
        val before = State(phone = "p")
        val reply = Reply(Answer(total = "old"))
        assertEquals(
            "old",
            before
                .read(Feed.TASKS, before, reply, 5)
                ?.tasks
                ?.answer
                ?.total,
        )
        assertNull(before.changed(Change.Awake, Answer(), 4).read(Feed.TASKS, before, reply, 5))
        val filtered = before.copy(choices = Choices(project = "x"))
        assertNull(filtered.read(Feed.TASKS, before, reply, 5))
        assertEquals(
            "old",
            filtered
                .read(Feed.DESK, before, reply, 5)
                ?.desk
                ?.answer
                ?.total,
        )
        val other = before.copy(phone = "q")
        assertSame(other, other.read(Feed.TASKS, before, reply, 5))
    }

    @Test
    fun whatIsReadAgain() {
        assertEquals(listOf(Feed.TASKS), Change.Label("C1", "open").feeds)
        assertEquals(listOf(Feed.TASKS, Feed.DESK), Change.Preset("week").feeds)
        assertEquals(listOf(Feed.TASKS, Feed.DESK), Change.Defaults.feeds)
        assertEquals(listOf(Feed.DESK), Change.Switch("a", true).feeds)
        assertEquals(listOf(Feed.DESK), Change.Reset("one").feeds)
    }

    @Test
    fun aFirstLoadThatFailedSaysSo() {
        assertNull(Snapshot().neverLoaded)
        val failed = Snapshot().result(null, Failure.NETWORK, 1)
        assertEquals("The first load failed. ${Failure.NETWORK.words}", failed.neverLoaded)
        assertNull(Snapshot(Answer(), 1).result(null, Failure.NETWORK, 2).neverLoaded)
        assertTrue(Snapshot().old(0))
        assertFalse(Snapshot(loaded = 0).old(60_000))
        assertTrue(Snapshot(loaded = 0).old(60_001))
        assertTrue("a clock set back", Snapshot(loaded = 10).old(0))
    }
}
