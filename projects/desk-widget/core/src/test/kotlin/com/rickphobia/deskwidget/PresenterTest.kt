package com.rickphobia.deskwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresenterTest {
    @Test
    fun missingAndUnknown() {
        val answer = json.decodeFromString<Answer>("""{"future":true,"auto":{"on":null}}""")
        val tasks = tasks(answer, false)
        assertEquals("–", tasks.total)
        assertEquals("–", tasks.auto)
        assertEquals("Waiting", tasks.waiting)
        assertTrue(tasks.rows.isEmpty())
        assertTrue(desk(answer).rows.isEmpty())
        assertEquals("–", desk(answer).chats)
    }

    @Test
    fun queueGroupsAndTabs() {
        val answer =
            json.decodeFromString<Answer>(
                """{"total":"7 tasks","finished":{"text":"Watched: 3","cards":[{"title":"Closed"}]},
            "filter":{"on":true},"auto":{"on":true,"words":"4 cards wait","levels":[{"name":"Low","on":true}]},
            "cards":[{"meta":"X","busy":"blocked"},{"meta":"Y","part":0,
            "due_text":"today","busy":"a chat is on it"}]}""",
            )
        val view = tasks(answer, false)
        assertEquals("7", view.total)
        assertEquals("3", view.done)
        assertEquals("Low", view.auto)
        assertEquals("Waiting 4", view.waiting)
        assertTrue(view.filtered)
        assertEquals(listOf("Working", "Next"), view.rows.filterIsInstance<Heading>().map { it.name })
        assertEquals(listOf("Y · today", "X · blocked"), view.rows.filterIsInstance<Task>().map { it.detail })
        assertEquals(
            "Closed",
            tasks(answer, true)
                .rows
                .filterIsInstance<Task>()
                .single()
                .card.title,
        )
        assertEquals("Waiting", tasks(Answer(auto = Auto(words = "Later 3")), false).waiting)
    }

    @Test
    fun autoLevelUsesTheSelectionThenFallsBackToItsValue() {
        val first = Option(name = "First", value = "a")
        val second = Option(name = "Second", value = "b", on = true)
        val auto = Auto(on = true, level = "a", levels = listOf(first, second))
        assertEquals("Second", tasks(Answer(auto = auto), false).auto)
        val fallback = auto.copy(levels = listOf(first))
        assertEquals("First", tasks(Answer(auto = fallback), false).auto)
        assertEquals("–", tasks(Answer(auto = fallback.copy(level = "unknown")), false).auto)
        assertEquals("–", tasks(Answer(auto = auto.copy(on = null)), false).auto)
    }

    @Test
    fun emptyListsSayWhatTheDeskSays() {
        val answer = Answer(empty = "Nothing here.", finished = Finished(text = "Watched: 0"))
        assertEquals("Nothing here.", tasks(answer, false).empty)
        assertEquals("Watched: 0", tasks(answer, true).empty)
        assertEquals("–", tasks(Answer(), true).empty)
        assertFalse(tasks(answer, false).filtered)
    }

    @Test
    fun aCutListNeverShowsAnExactCount() {
        val answer = Answer(cards = listOf(Card(title = "One"), Card(title = "Two")))
        assertEquals(Heading("Next", "2"), tasks(answer, false).rows.first())
        assertEquals(Heading("Next", "2+"), tasks(answer.copy(more = 5), false).rows.first())
    }

    @Test
    fun orderedPlansSharedKeepAndJobs() {
        val answer =
            json.decodeFromString<Answer>(
                """{"accounts":[{"plan":"p","five":{"left":0},"week":{"left":100},
                "kept":{"five":0,"week":8,"shared":"all"}},
            {"plan":"b","stale":true},{"plan":"p","use":{"on":false},"five":{"left":19.99}}],
            "jobs":{"run":{"now":"p"},"build":{"now":"p"},"check":{"now":"p"}},
            "usage":{"presets":[{"name":"Small","on":true}]},"chats":[{"on":false},{"on":true}]}""",
            )
        val view = desk(answer)
        assertEquals("Small", view.usage)
        assertEquals("1/2", view.chats)
        assertEquals(listOf("P", "B"), view.rows.filter { it.head }.map { it.name })
        assertEquals(Job.entries, view.rows.first().jobs)
        assertNull(view.rows.first().gift)
        val first = view.rows[1]
        assertEquals("0", first.five.number)
        assertTrue(first.five.low)
        assertNull(first.five.keep)
        assertEquals("100", first.week.number)
        assertEquals(8, first.week.keep)
        assertEquals("19", view.rows[2].five.number)
        assertTrue(view.rows[2].pale)
        assertTrue(view.rows.last().pale)
        assertEquals(
            "–",
            view.rows
                .last()
                .week.number,
        )
        val gift = desk(answer.copy(refill = Refill("b", "Fri")))
        assertEquals("Fri", gift.rows.single { it.plan == "b" }.gift)
        assertEquals("B", gift.rows.last().name)
    }

    @Test
    fun singleAccountAndRefillWithJobs() {
        val answer =
            Answer(
                accounts = listOf(Account(name = "Test", plan = "test", saved = 1)),
                jobs = Jobs(run = Assignment("test")),
                chats = listOf(Option()),
            )
        assertEquals(1, desk(answer.copy(jobs = Jobs())).rows.single().saved)
        assertEquals("–/1", desk(answer).chats)
        val rows = desk(answer.copy(refill = Refill("test", "Wed 14:00"))).rows
        assertEquals("Wed 14:00", rows.first().gift)
        assertEquals(listOf(Job.RUN), rows.first().jobs)
        assertEquals(1, rows.last().saved)
    }

    @Test
    fun `an account's own line never holds a refill, nor a saved one beside job icons`() {
        for (saved in listOf(null, 0, 1)) {
            for (run in listOf(null, "test")) {
                for (refill in listOf(null, Refill("test", "Wed 14:00"))) {
                    val account = Account(name = "Test", plan = "test", saved = saved)
                    val jobs = Jobs(run = Assignment(run))
                    val rows = desk(Answer(accounts = listOf(account), jobs = jobs, refill = refill)).rows
                    val own = rows.single { it.account != null }
                    val label = "$saved $run $refill"
                    assertNull(label, own.gift)
                    assertTrue(label, own.saved == null || own.jobs.isEmpty())
                    assertEquals(label, refill?.short, rows.first().gift)
                    assertEquals(label, run != null, Job.RUN in rows.first().jobs)
                }
            }
        }
    }

    @Test
    fun partialLoad() {
        val full = load("4 of 4 builders · CPU 23% · memory 2.4 of 8.0 GB")
        assertTrue(full.hot)
        assertEquals("4 of 4", full.builders)
        assertEquals("2.4 of 8.0 GB", full.memory)
        assertTrue(load("5 of 4 builders").hot)
        assertFalse(load("3 of 4 builders · CPU 74%").hot)
        assertFalse(load("CPU 74%").hot)
        assertTrue(load("CPU 75%").hot)
        assertNull(load("busy").cpu)
        assertNull(load(null).memory)
    }

    @Test
    fun budgetForBothWindowsAndTenRows() {
        for (width in listOf(300, 369, 412)) {
            for (font in listOf(1f, 1.3f)) {
                val size = dimensions(width, 302, font, 10)
                assertTrue(size.name + 2 * (size.bar + size.number + size.time) <= width - 24)
                assertEquals(size.sp * font, size.textDp, .001f)
                assertTrue(size.time >= size.textDp * 3.3f)
                assertTrue(size.bar >= 16)
                assertTrue(size.time >= 3.3 * size.sp * font)
                assertTrue(size.number >= 1.7 * size.sp * font)
                assertTrue(size.row * 10 <= 254)
            }
        }
    }

    @Test
    fun `a short plan name keeps its room beside job icons`() {
        for (width in listOf(300, 369, 412)) {
            for (font in listOf(1f, 1.15f, 1.3f)) {
                for (jobs in 1..3) {
                    val size = dimensions(width, 407, font, 10, jobs)
                    val label = "$width $font $jobs $size"
                    assertTrue(label, size.name - jobs * (size.icon + 2) >= 3.6f * size.textDp)
                    assertTrue(label, size.bar >= 16)
                    assertTrue(label, size.name + 2 * (size.bar + size.number + size.time) <= width - 24)
                }
            }
        }
    }

    @Test
    fun `each window shows the time left until it resets`() {
        val now = 1_798_380_000L
        val five = Window(50.0, resets = now + 5 * 3600 + 31 * 60, short = "Mon")
        val week = Window(50.0, resets = now + (5 * 24 + 21) * 3600, short = "3 Jan")
        val line = desk(Answer(accounts = listOf(Account(five = five, week = week))), now).rows.last()
        assertEquals("5h31m", line.five.time)
        assertEquals("5d21h", line.week.time)
        assertEquals("Mon", Line("Example", Account(five = Window(50.0, short = "Mon")), now = now).five.time)
        val texts = listOf(0L, -90L, 59L, 60L, 3599L, 3600L, 7500L, 35_999L, 36_000L, 86_399L, 86_400L).map(::remaining)
        assertEquals(
            listOf("now", "now", "now", "1m", "59m", "1h00m", "2h05m", "9h59m", "10h", "23h", "1d0h"),
            texts,
        )
    }
}
