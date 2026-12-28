package com.rickphobia.deskwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangeTest {
    private val filters =
        Choices(done = true, project = "p", importance = "extra", date = "week", sort = "own", top = "5")
    private val list = """"project":"p","importance":"extra","date":"week","sort":"own","top":"5""""

    private fun body(
        change: Change,
        choices: Choices = Choices(),
    ) = change.with(choices).body().decodeToString()

    @Test
    fun eachChangeHasItsExactBody() {
        val bodies =
            listOf(
                Change.Label("C1", "none") to """{"call":"label","args":{"id":"C1","label":"none"}}""",
                Change.Due("C1", "2027-01-04") to """{"call":"due","args":{"id":"C1","due":"2027-01-04"}}""",
                Change.Move("C2", "C1", true) to """{"call":"move","args":{"id":"C2","before":"C1"}}""",
                Change.Move("C1", "C2", false) to """{"call":"move","args":{"id":"C1","after":"C2"}}""",
                Change.Level("normal") to """{"call":"auto","args":{"level":"normal"}}""",
                Change.Level("off") to """{"call":"auto","args":{"level":"off","sure":"1"}}""",
                Change.Preset("5h") to """{"call":"usage","args":{"preset":"5h"}}""",
                Change.UseAll(listOf("codex:one", "claude"), 1798400000, "0") to
                    """{"call":"usage","args":{"preset":"all","plans":"codex:one,claude",""" +
                    """"by":"1798400000","sure":"1","until":"0"}}""",
                Change.UseAll(listOf("claude"), 1798400000, null) to
                    """{"call":"usage","args":{"preset":"all","plans":"claude","by":"1798400000","sure":"1"}}""",
                Change.Keep("claude", "week", 20) to
                    """{"call":"usage","args":{"plan":"claude","window":"week","keep":"20"}}""",
                Change.Used("helpers", false) to """{"call":"usage","args":{"plan":"helpers","used":"0"}}""",
                Change.Order("build", listOf("b", "a")) to
                    """{"call":"roles","args":{"role":"build","order":"b,a"}}""",
                Change.Effort("build", "a", "high") to
                    """{"call":"roles","args":{"role":"build","ai":"a","effort":"high"}}""",
                Change.Defaults to """{"call":"roles","args":{"reset":"1"}}""",
                Change.Asleep("09:00", null) to """{"call":"sleep","args":{"on":"1","until":"09:00"}}""",
                Change.Asleep("08:00", true) to """{"call":"sleep","args":{"on":"1","until":"08:00","pause":"1"}}""",
                Change.Asleep("08:00", false) to """{"call":"sleep","args":{"on":"1","until":"08:00","pause":"0"}}""",
                Change.Awake to """{"call":"sleep","args":{"on":"0"}}""",
                Change.Idea("a\nb", null, null) to """{"call":"idea","args":{"text":"a\nb"}}""",
                Change.Idea("a", "extra", "none") to
                    """{"call":"idea","args":{"text":"a","label":"extra","due":"none"}}""",
                Change.Switch("ee", false) to """{"call":"switch","args":{"id":"ee","on":"0"}}""",
                Change.Reset("one", "0123456789abcdef") to
                    """{"call":"reset","args":{"account":"one","press":"0123456789abcdef","sure":"1"}}""",
            )
        for ((change, body) in bodies) assertEquals(body, body(change))
    }

    @Test
    fun hisFiltersGoWithEveryChangeThatAnswersTheList() {
        assertEquals(
            """{"call":"label","args":{$list,"id":"C1","label":"open"}}""",
            body(Change.Label("C1", "open"), filters),
        )
        assertEquals("""{"call":"sleep","args":{$list,"on":"0"}}""", body(Change.Awake, filters))
        assertEquals("""{"call":"switch","args":{"id":"ee","on":"1"}}""", body(Change.Switch("ee", true), filters))
        assertFalse("project" in body(Change.Reset("one", "p"), filters))
    }

    @Test
    fun onlyTheseNeedASecondTap() {
        assertTrue(Change.Level("off").sure)
        assertTrue(Change.UseAll(listOf("claude"), 1, null).sure)
        assertTrue(Change.Reset("one").sure)
        assertFalse(Change.Level("normal").sure)
        assertFalse(Change.Preset("week").sure)
        assertFalse(Change.Switch("ee", false).sure)
    }

    @Test
    fun aSecondTapCountsInTimeOnly() {
        val off = Change.Level("off")
        val (first, sent) = Sure().tap(off, 1000)
        assertFalse(sent)
        assertTrue(first.armed(off, 5999))
        assertTrue(first.tap(off, 5999).second)
        assertFalse(first.armed(off, 6000))
        assertEquals(5000, first.left(1000))
        assertEquals(0, first.left(7000))
        val (late, again) = first.tap(off, 6000)
        assertFalse(again)
        assertTrue(late.armed(off, 10_999))
    }

    @Test
    fun aSecondTapOnAnotherButtonIsAFirstTapThere() {
        val first = Sure().tap(Change.UseAll(listOf("claude"), 9, "0"), 0).first
        val (other, sent) = first.tap(Change.UseAll(listOf("claude", "lake"), 9, "0"), 100)
        assertFalse(sent)
        assertFalse(other.armed(Change.UseAll(listOf("claude"), 9, "0"), 100))
        val (plain, plainSent) = first.tap(Change.Preset("week"), 100)
        assertTrue(plainSent)
        assertFalse(plain.armed(Change.UseAll(listOf("claude"), 9, "0"), 100))
    }

    @Test
    fun aSearchIsCleanedAndNeverEmpty() {
        assertEquals(mapOf("q" to "a b"), findCall(" a\nb ", false)?.args)
        assertEquals(mapOf("q" to "a", "show" to "finished"), findCall("a", true)?.args)
        assertEquals(mapOf("show" to "finished"), findCall("  ", true)?.args)
        assertEquals(null, findCall("  ", false))
        assertEquals(200, findCall("x".repeat(300), false)?.args?.get("q")?.length)
        assertEquals("""{"call":"card","args":{"id":"C1"}}""", cardCall("C1").body().decodeToString())
        assertEquals(100, Call("usage", emptyMap()).patience)
        assertEquals(50, Call("label", emptyMap()).patience)
    }
}
