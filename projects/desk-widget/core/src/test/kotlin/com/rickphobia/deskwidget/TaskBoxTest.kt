package com.rickphobia.deskwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** Every tappable part of a box, also those inside a row of chips. */
internal fun Sheet.picks(): List<Pick> =
    items.flatMap {
        when (it) {
            is Pick -> listOf(it)
            is Chips -> it.picks
            is Buttons -> listOf(it.name) + it.picks
            else -> emptyList()
        }
    }

internal fun Sheet.pick(name: String): Pick = picks().first { it.name == name }

internal fun Sheet.sends(name: String): Change? = (pick(name).tap as? Tap.Send)?.change

internal fun Sheet.words(): List<String> = items.filterIsInstance<Words>().map { it.text }

internal val noon: ZonedDateTime = ZonedDateTime.of(2026, 12, 27, 12, 0, 0, 0, ZoneId.of("Asia/Kuala_Lumpur"))

class TaskBoxTest {
    private val answer =
        json.decodeFromString<Answer>(
            """{"sort":{"moves":true,"options":[{"value":"importance","name":"Importance","on":true},
            {"value":"own","name":"My own","on":false}]},
            "choices":[{"key":"project","name":"Project","options":[{"value":"","name":"All","on":true},
            {"value":"p","name":"P","on":false}]},{"key":"future","options":[{"value":"x"}]},
            {"key":"importance","options":[{"value":"normal","name":"Usual","dot":"#112233"}]}],
            "cards":[{"id":"C9","part":0},
            {"id":"C1","name":"T-1","title":"One","part":1,"label":"normal","due":"2026-12-28"},
            {"id":"C2","part":1},{"id":"C3","part":2}],
            "finished":{"cards":[{"id":"C4","name":"T-4","title":"Four"}]},
            "auto":{"on":true,"words":"3 wait for room","confirm":"Two chats stop.","spending":"Uses a plan",
            "levels":[{"value":"off","name":"Off","on":false},{"value":"normal","name":"Normal","on":true},
            {"value":"everything","name":"Everything","on":false}],
            "chats":[{"name":"a","text":"a","state":"saved"}]},
            "sleep":{"on":true,"words":"Until 8","pause":{"on":false,"can":true,"name":"Pause it"},
            "times":[{"value":"08:00","name":"8:00","on":true,"pause":true},
            {"value":"09:00","name":"9:00","pause":false}]}}""",
        )
    private val facts = Facts(tasks = answer, now = noon)

    private fun open(
        kind: Kind,
        of: String = "",
        with: Facts = facts,
    ) = sheet(Box(kind, of), with)

    @Test
    fun auto() {
        val box = open(Kind.AUTO)
        assertEquals(Change.Level("off"), box.sends("Off"))
        assertEquals("Tap again: turn Auto off and stop its chats", box.pick("Off").sure)
        assertEquals("Two chats stop.", box.pick("Off").note)
        assertEquals(Change.Level("everything"), box.sends("Everything"))
        assertTrue(box.pick("Normal").on)
        assertNull("what is so isn't sent again", box.pick("Normal").tap)
        assertEquals(listOf("Uses a plan", "a · saved"), box.words())
        assertEquals(listOf(NOTHING), open(Kind.AUTO, with = Facts(now = noon)).words())
    }

    @Test
    fun waiting() {
        assertEquals(listOf("3 wait for room"), open(Kind.WAITING).words())
        assertEquals(listOf("The desk gives no reason."), open(Kind.WAITING, with = Facts(now = noon)).words())
    }

    @Test
    fun sleep() {
        val box = open(Kind.SLEEP)
        assertEquals(Change.Awake, box.sends("I'm up"))
        assertEquals(Change.Asleep("08:00", false), box.sends("8:00"))
        assertEquals("no pause for this time", Change.Asleep("09:00", null), box.sends("9:00"))
        val draft = (box.pick("Pause it").tap as Tap.Write).draft
        assertEquals(Change.Asleep("08:00", true), open(Kind.SLEEP, with = facts.copy(draft = draft)).sends("8:00"))
        val never = answer.copy(sleep = answer.sleep.copy(on = false, pause = Pause(can = false)))
        val without = open(Kind.SLEEP, with = facts.copy(tasks = never))
        assertEquals(listOf("8:00", "9:00"), without.picks().map { it.name })
        assertEquals(Change.Asleep("08:00", null), without.sends("8:00"))
        assertEquals(listOf(NOTHING), open(Kind.SLEEP, with = Facts(now = noon)).words())
    }

    @Test
    fun orderAndFilters() {
        val mine = Choices(done = true, project = "p")
        val box = open(Kind.ORDER, with = facts.copy(choices = mine))
        assertEquals(Tap.Filter(mine.copy(sort = "own")), box.pick("My own").tap)
        assertEquals(Tap.Filter(mine.copy(project = "")), box.pick("All").tap)
        assertTrue(box.pick("P").on)
        assertFalse(box.pick("All").on)
        assertTrue("the desk's own order counts", box.pick("Importance").on)
        assertEquals(Tap.Filter(Choices(done = true)), box.pick("Clear").tap)
        assertEquals(Tap.Filter(mine.copy(importance = "normal")), box.pick("Usual").tap)
        assertFalse("a filter this app doesn't know", box.picks().any { it.name == "x" })
        assertFalse(open(Kind.ORDER).picks().any { it.name == "Clear" })
        assertEquals(listOf(NOTHING), open(Kind.ORDER, with = Facts(now = noon)).words())
    }

    @Test
    fun idea() {
        assertNull("nothing typed", open(Kind.IDEA).pick("Save").tap)
        val draft = Draft(text = " buy\u0000 a fan ", label = "normal", due = "2026-12-28")
        val box = open(Kind.IDEA, with = facts.copy(draft = draft))
        assertEquals(Change.Idea("buy a fan", "normal", "2026-12-28"), box.sends("Save"))
        assertTrue(box.pick("Usual").on)
        assertTrue(box.pick("Tomorrow").on)
        assertEquals("extra", (box.pick("Extra").tap as Tap.Write).draft.label)
        assertEquals("2027-01-03", (box.pick("In a week").tap as Tap.Write).draft.due)
        val long = open(Kind.IDEA, with = facts.copy(draft = Draft(text = "x".repeat(4001))))
        assertNull(long.pick("Save").tap)
        assertEquals(
            "x",
            box.items
                .filterIsInstance<Field>()
                .first()
                .write("x")
                .text,
        )
        val empty = open(Kind.IDEA, with = Facts(draft = Draft(text = "a"), now = noon))
        assertEquals(Change.Idea("a", null, null), empty.sends("Save"))
    }

    @Test
    fun whatHeTypedStaysUntilItIsSaved() {
        val draft = Draft(text = "a", date = "31 Jan", dating = true, query = "q", time = "18:30", plans = listOf("x"))
        assertEquals("", draft.sent(Change.Idea("a", null, null)).text)
        assertEquals("q", draft.sent(Change.Idea("a", null, null)).query)
        assertEquals("typed on meanwhile", draft, draft.sent(Change.Idea("b", null, null)))
        assertEquals("a", draft.sent(Change.Due("C1", "none")).text)
        assertEquals("", draft.sent(Change.Due("C1", "none")).date)
        assertEquals("", draft.sent(Change.UseAll(listOf("x"), 1, null)).time)
        assertEquals(draft, draft.sent(Change.Label("C1", "open")))
        assertEquals(draft, json.decodeFromString<Draft>(json.encodeToString(draft)))
    }

    @Test
    fun search() {
        assertNull(open(Kind.SEARCH).pick("Search").tap)
        val draft = Draft(query = "fan")
        val asked = open(Kind.SEARCH, with = facts.copy(draft = draft))
        assertEquals(Tap.Find(Call("find", mapOf("q" to "fan"))), asked.pick("Search").tap)
        assertEquals(Tap.Write(draft.copy(finished = true)), asked.pick("Also finished cards").tap)
        val found =
            Answer(
                text = "2 found",
                cards = listOf(Card("C1", "T-1", "One", date = "2026-12-28"), Card(title = "No ID")),
            )
        val box = open(Kind.SEARCH, with = facts.copy(draft = draft, found = found))
        assertEquals(Tap.Open(Box(Kind.CARD, "C1")), box.pick("One").tap)
        assertEquals("T-1 · due Mon 28 Dec", box.pick("One").note)
        assertNull(box.pick("No ID").tap)
        val none = open(Kind.SEARCH, with = facts.copy(found = Answer(empty = "No task has these words.")))
        assertEquals(listOf("No task has these words."), none.words())
    }

    @Test
    fun card() {
        val card = Answer(id = "C1", name = "T-1", title = "One", about = "It does a thing.", files = "The program")
        val box = open(Kind.CARD, "C1", facts.copy(card = card))
        assertEquals("T-1", box.title)
        assertEquals(listOf("One", "It does a thing.", "Works on: The program"), box.words())
        assertEquals(Change.Label("C1", "important"), box.sends("Important"))
        assertNull(box.pick("Usual").tap)
        assertEquals(
            Change.Label("C1", "none"),
            box.picks().first { it.name == "None" }.let { (it.tap as Tap.Send).change },
        )
        assertEquals(Change.Due("C1", "2026-12-27"), box.sends("Today"))
        assertTrue(box.pick("Tomorrow").on)
        assertEquals(Change.Due("C1", "2027-01-03"), box.sends("In a week"))
        assertNull("it is the first", box.pick("Top").tap)
        assertNull(box.pick("Up").tap)
        assertEquals(Change.Move("C1", "C2", before = false), box.sends("Down"))
        val last = open(Kind.CARD, "C3")
        assertEquals(Change.Move("C3", "C1", before = true), last.sends("Top"))
        assertEquals(Change.Move("C3", "C2", before = true), last.sends("Up"))
        assertNull(last.pick("Down").tap)
        assertEquals(Tap.Page, box.pick("Open the desk's page").tap)
    }

    @Test
    fun anotherDate() {
        val asked = (open(Kind.CARD, "C1").pick("Another").tap as Tap.Write).draft
        assertTrue(asked.dating)
        val typed = open(Kind.CARD, "C1", facts.copy(draft = asked.copy(date = "31 Jan")))
        assertEquals(Change.Due("C1", "2027-01-31"), typed.sends("Use this date"))
        assertNull(open(Kind.CARD, "C1", facts.copy(draft = asked.copy(date = "3"))).pick("Use this date").tap)
        val far = answer.copy(cards = listOf(Card("C1", date = "2027-02-01")))
        assertTrue(open(Kind.CARD, "C1", facts.copy(tasks = far)).pick("Mon 1 Feb").on)
        val idea = open(Kind.IDEA, with = facts.copy(draft = Draft(text = "a", dating = true, date = "31 Jan")))
        assertNull("the date is still being typed", idea.pick("Save").tap)
        assertEquals("2027-01-31", (idea.pick("Use this date").tap as Tap.Write).draft.due)
    }

    @Test
    fun cardsThatCannotChange() {
        val closed = open(Kind.CARD, "C4", facts.copy(card = Answer(state = "closed", about = "Done.")))
        assertEquals("T-4 · closed", closed.title)
        assertEquals(listOf("Four", "Done."), closed.words())
        assertEquals(listOf("Open the desk's page"), closed.picks().map { it.name })
        val unknown = open(Kind.CARD, "C8")
        assertEquals("Card", unknown.title)
        assertEquals(listOf("–"), unknown.words())
        assertEquals(1, unknown.picks().size)
        val fixed = answer.copy(sort = Sort())
        assertFalse(open(Kind.CARD, "C2", facts.copy(tasks = fixed)).picks().any { it.name == "Top" })
        assertFalse("a chat is on it", open(Kind.CARD, "C9").picks().any { it.name == "Top" })
    }
}
