package com.rickphobia.deskwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskBoxTest {
    private val now = noon.toEpochSecond()
    private val answer =
        json.decodeFromString<Answer>(
            """{"load":{"texts":["2 of 4 builders · CPU 23% · memory 2.4 of 8.0 GB","2/4 builders · CPU 23% · RAM 2.4/8.0 GB"]},
            "chats":[{"id":"a","name":"Claude a","on":true},{"id":"agy","name":"agy b","on":false},
            {"id":"codex","name":"Codex","on":null}],
            "refill":{"plan":"codex","short":"Fri","long":"Fri 1 Jan 8:00","how":"around"},
            "usage":{"words":"All is normal","note":"A note","most":95,"step":5,
            "presets":[{"value":"normal","name":"Normal","on":true},{"value":"week","name":"This week","on":false},
            {"value":"all","name":"Use it all","on":false}],
            "ticks":[{"plan":"claude","name":"Claude","text":"50% left","refills":${now + 900},"on":true,
            "who":"Your chats","stops":"your chats stop"},
            {"plan":"codex:one","name":"Codex one","refills":${now + 500.0},"on":false,"stops":"checks stop"}],
            "ends":[{"value":0,"name":"Each plan's own refill"},{"value":${now + 100},"name":"8:00"}],
            "keep":[{"plan":"codex","name":"Codex","numbers":[{"window":"week","value":93},{"window":"5h","value":null}]}],
            "accounts":[{"plan":"claude","used":true,"up":true,"can_up":true,"keep_plan":"claude"},
            {"plan":"codex:one","used":false,"up":false,"can_up":true,"keep_plan":"codex"},
            {"plan":"one","used":true,"can_up":true,"keep_plan":"one"},{"plan":"helpers","used":true}]},
            "accounts":[{"id":"claude","name":"Claude","plan":"claude"},
            {"id":"one","name":"one","plan":"codex","saved":2,"stale":true,"five":{"left":71.9,"long":"today 14:00"},
            "week":{"left":null,"short":"Tue"},"kept":{"week":3,"five":0,"shared":"Codex two"},"use":{"on":false}},
            {"id":"one","name":"one","plan":"gemini","use":{"on":true}},
            {"id":"two","name":"two","plan":"gemini","use":{"on":true,"shared":true}},
            {"id":"three","name":"three","plan":"gemini"}]}""",
        )
    private val roles =
        json.decodeFromString<Answer>(
            """{"roles":{"touched":true,"rows":[{"role":"build","name":"Builds","about":"","now":"X builds","next":"Y",
            "ais":[{"ai":"x","name":"X","text":"works now","effort":"high","default":"low","efforts":["high","low"]},
            {"ai":"y","name":"Y"},{"ai":"v","name":"V"}],"more":[{"ai":"z","name":"Z"}]}]}}""",
        )
    private val facts = Facts(tasks = roles, desk = answer, now = noon)
    private val nothing = Facts(now = noon)

    private fun open(
        kind: Kind,
        of: String = "",
        with: Facts = facts,
    ) = sheet(Box(kind, of), with)

    @Test
    fun cpu() {
        assertEquals(listOf("Builders 2 of 4", "CPU 23%", "Memory 2.4 of 8.0 GB"), open(Kind.CPU).words())
        assertEquals(listOf("Builders –", "CPU –", "Memory –"), open(Kind.CPU, with = nothing).words())
    }

    @Test
    fun usage() {
        val box = open(Kind.USAGE)
        assertEquals(Change.Preset("week"), box.sends("This week"))
        assertNull(box.pick("Normal").tap)
        assertEquals(Tap.Open(Box(Kind.ALL)), box.pick("Use it all").tap)
        assertEquals(listOf("All is normal", "A note"), box.words())
        val (week, five) = box.items.filterIsInstance<Buttons>()
        assertEquals("Codex, week 93%", week.name.name)
        assertEquals(Tap.Send(Change.Keep("codex", "week", 88)), week.picks[0].tap)
        assertEquals("not past the most", Tap.Send(Change.Keep("codex", "week", 95)), week.picks[1].tap)
        assertEquals("Codex, 5 hours –", five.name.name)
        assertTrue(five.picks.all { it.tap == null })
        assertEquals(listOf(NOTHING), open(Kind.USAGE, with = nothing).words())
    }

    @Test
    fun keptNumbersStayInTheirLimits() {
        fun taps(
            usage: Usage,
            value: Int?,
        ) = (
            keep(
                usage,
                "p",
                WEEK,
                value,
            ) as Buttons
        ).picks.map { ((it.tap as? Tap.Send)?.change as? Change.Keep)?.keep }
        assertEquals(listOf(0, 8), taps(Usage(most = 95, step = 5), 3))
        assertEquals(listOf(null, 5), taps(Usage(most = 95, step = 5), 0))
        assertEquals(listOf(90, null), taps(Usage(most = 95, step = 5), 95))
        assertEquals("the door takes two digits", listOf(93, 99), taps(Usage(most = 100, step = 5), 98))
        assertEquals("no step sent", listOf(null, null), taps(Usage(most = 95), 10))
        assertEquals("no most sent", listOf(5, null), taps(Usage(step = 5), 10))
    }

    @Test
    fun useItAll() {
        val box = open(Kind.ALL)
        assertEquals(Change.UseAll(listOf("claude"), now + 900, "0"), box.sends("Use it all"))
        assertEquals("Tap again: use up Claude", box.pick("Use it all").sure)
        assertEquals("50% left · Your chats", box.pick("Claude").note)
        assertEquals(listOf("your chats stop"), box.words())
        val both = (box.pick("Codex one").tap as Tap.Write).draft
        val two = open(Kind.ALL, with = facts.copy(draft = both))
        assertEquals(Change.UseAll(listOf("claude", "codex:one"), now + 900, "0"), two.sends("Use it all"))
        assertEquals(listOf("your chats stop", "checks stop"), two.words())
        val ended = (two.pick("8:00").tap as Tap.Write).draft
        val end = open(Kind.ALL, with = facts.copy(draft = ended))
        assertEquals(Change.UseAll(listOf("claude", "codex:one"), now + 900, "${now + 100}"), end.sends("Use it all"))
        val none = (box.pick("Claude").tap as Tap.Write).draft
        assertNull(open(Kind.ALL, with = facts.copy(draft = none)).pick("Use it all").tap)
    }

    @Test
    fun useItAllUntilATypedTime() {
        val typed = open(Kind.ALL, with = facts.copy(draft = Draft(time = "12:30")))
        assertEquals(Change.UseAll(listOf("claude"), now + 900, "${now + 1800}"), typed.sends("Use it all"))
        assertFalse(typed.pick("8:00").on)
        val wrong = open(Kind.ALL, with = facts.copy(draft = Draft(time = "12")))
        assertNull("never without the end he typed", wrong.pick("Use it all").tap)
        assertTrue("That isn't a time yet." in wrong.words())
        val untold = answer.copy(usage = Usage(ticks = listOf(Tick("claude", on = true))))
        assertNull(open(Kind.ALL, with = facts.copy(desk = untold)).pick("Use it all").tap)
        val chosen = open(Kind.ALL, with = facts.copy(desk = untold, draft = Draft(time = "13:00")))
        assertEquals(Change.UseAll(listOf("claude"), now + 3600, "${now + 3600}"), chosen.sends("Use it all"))
        assertTrue(NOTHING in open(Kind.ALL, with = nothing).words())
    }

    @Test
    fun chats() {
        val box = open(Kind.CHATS)
        assertEquals(listOf("Claude", "Codex", "Gemini"), box.items.filterIsInstance<Header>().map { it.text })
        assertEquals(Change.Switch("a", false), box.sends("Claude a"))
        assertEquals(Change.Switch("agy", true), box.sends("agy b"))
        assertNull(box.pick("Codex").tap)
        assertEquals("–", box.pick("Codex").note)
        assertEquals(listOf(NOTHING), open(Kind.CHATS, with = nothing).words())
    }

    @Test
    fun aJob() {
        val box = open(Kind.JOB, "BUILD")
        assertEquals("Builds", box.title)
        assertEquals(listOf("X builds", "Y"), box.words())
        assertNull("it is the first", box.pick("1. X").tap)
        assertEquals(Change.Order("build", listOf("v", "x", "y")), box.sends("3. V"))
        assertEquals(Change.Order("build", listOf("z", "x", "y", "v")), box.sends("Z"))
        val ups = box.items.filterIsInstance<Buttons>().map { (it.picks.single().tap as? Tap.Send)?.change }
        assertEquals(
            listOf(null, Change.Order("build", listOf("y", "x", "v")), Change.Order("build", listOf("x", "v", "y"))),
            ups,
        )
        assertEquals(Change.Effort("build", "x", "low"), box.sends("low (default)"))
        assertNull(box.pick("high").tap)
        assertEquals(Change.Defaults, box.sends("Back to the defaults"))
        assertEquals(listOf(NOTHING), open(Kind.JOB, "RUN").words())
        assertEquals("Check", open(Kind.JOB, "CHECK", nothing).title)
        val plain = roles.copy(roles = roles.roles.copy(touched = false))
        assertFalse(
            open(Kind.JOB, "BUILD", facts.copy(tasks = plain)).picks().any { it.name == "Back to the defaults" },
        )
    }

    @Test
    fun anAccount() {
        val box = open(Kind.ACCOUNT, "codex/one")
        assertEquals(
            listOf("5 hours: 71% left · today 14:00", "Week: – · Tue", "An old reading.", "Shared with Codex two."),
            box.words(),
        )
        val (week, five) = box.items.filterIsInstance<Buttons>()
        assertEquals("week 3%", week.name.name)
        assertEquals(listOf(0, 8), week.picks.map { ((it.tap as Tap.Send).change as Change.Keep).keep })
        assertEquals(listOf(null, Tap.Send(Change.Keep("codex", "5h", 5))), five.picks.map { it.tap })
        assertEquals(
            "not Gemini's account of that name",
            Change.Used("codex:one", true),
            box.sends("Helpers may use it"),
        )
        val open = box.pick("Use it up").tap as Tap.Open
        assertEquals(Box(Kind.ALL), open.box)
        assertEquals("one used up already stays ticked", listOf("claude", "codex:one"), open.draft?.plans)
        assertEquals(Change.Reset("one"), box.sends("Use a saved refill"))
        assertEquals("Tap again: use 1 of 2 for one", box.pick("Use a saved refill").sure)
    }

    @Test
    fun otherAccounts() {
        assertEquals(Change.Preset("normal"), open(Kind.ACCOUNT, "claude/claude").sends("Being used up"))
        val own = open(Kind.ACCOUNT, "gemini/one")
        assertEquals(Change.Used("one", false), own.sends("Helpers may use it"))
        assertFalse("the desk has no tick for it", own.picks().any { it.name == "Use it up" })
        assertFalse(own.picks().any { it.name == "Use a saved refill" })
        val helper = open(Kind.ACCOUNT, "gemini/two")
        assertEquals(Change.Used("helpers", false), helper.sends("Helpers may use it"))
        assertEquals("Yes · Shared with other accounts", helper.pick("Helpers may use it").note)
        val unknown = open(Kind.ACCOUNT, "gemini/three")
        assertNull(unknown.pick("Helpers may use it").tap)
        assertEquals("–", unknown.pick("Helpers may use it").note)
        assertEquals(listOf("5 hours: – · –", "Week: – · –"), unknown.words())
        assertTrue("nothing is kept of it", unknown.items.none { it is Buttons || it is Header })
        assertEquals(listOf(NOTHING), open(Kind.ACCOUNT, "gone/one").words())
    }

    @Test
    fun aFreeRefill() {
        assertEquals(listOf("Around Fri 1 Jan 8:00"), open(Kind.REFILL, "codex").words())
        assertEquals(listOf(NOTHING), open(Kind.REFILL, "claude").words())
    }
}
