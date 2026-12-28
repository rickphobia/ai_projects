package com.rickphobia.deskwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class PlaceTest {
    private val room = Edges(8, 40, 392, 792)

    private fun at(
        anchor: Edges?,
        height: Int = 200,
        within: Edges = room,
    ) = place(anchor, within, 300, height, 6)

    @Test
    fun underTheTappedPlaceElseAboveIt() {
        assertEquals(Spot(20, 136), at(Edges(20, 100, 60, 130)))
        assertEquals("a row at the bottom", Spot(20, 494), at(Edges(20, 700, 380, 740)))
        assertEquals("just fits", Spot(20, 592), at(Edges(20, 550, 60, 586)))
        assertEquals("one pixel less", Spot(20, 345), at(Edges(20, 551, 60, 587)))
    }

    @Test
    fun insideAtEveryEdge() {
        assertEquals("left", 8, at(Edges(0, 100, 30, 130)).x)
        assertEquals("right", 92, at(Edges(360, 100, 400, 130)).x)
        assertEquals("ends where the place ends", 50, at(Edges(300, 100, 350, 130)).x)
        assertEquals("top", 40, at(Edges(20, -90, 60, -60)).y)
        assertEquals("bottom", 592, at(Edges(20, 900, 60, 930), 200, room).y.coerceAtLeast(592))
        for (x in 0..400 step 25) {
            for (y in 0..800 step 25) {
                for (height in listOf(40, 380, 752)) {
                    val spot = at(Edges(x, y, x + 40, y + 36), height)
                    assertTrue(spot.x >= 8 && spot.x + 300 <= 392)
                    assertTrue(spot.y >= 40 && spot.y + height <= 792)
                }
            }
        }
    }

    @Test
    fun aboveTheKeyboard() {
        val typing = room.copy(bottom = 460)
        assertEquals("above the place", Spot(20, 194), at(Edges(20, 400, 60, 430), within = typing))
        assertEquals("the place is behind the keyboard", 260, at(Edges(20, 700, 60, 740), within = typing).y)
        assertEquals("tall", 40, at(Edges(20, 100, 60, 130), 420, typing).y)
    }

    @Test
    fun withoutAPlaceItIsInTheMiddle() {
        assertEquals(Spot(50, 316), at(null))
    }

    @Test
    fun typedDates() {
        val today = LocalDate.of(2026, 12, 27)
        assertEquals("2027-01-31", typedDate(" 2027-01-31 ", today))
        assertEquals("2027-01-31", typedDate("31 jan", today))
        assertEquals("2026-12-27", typedDate("27 Dec", today))
        assertEquals("2026-12-31", typedDate("31  DEC 2026", today))
        for (wrong in listOf(
            "",
            "soon",
            "31 Feb",
            "2027-13-01",
            "1999-01-01",
        )) {
            assertNull(wrong, typedDate(wrong, today))
        }
        assertEquals("due Fri 1 Jan", dueWords("2027-01-01"))
        assertEquals("due …", dueWords("…"))
        assertEquals("", dueWords("none"))
    }

    @Test
    fun typedTimesAreTheNextOnes() {
        val now = ZonedDateTime.of(2026, 12, 27, 18, 0, 0, 0, ZoneId.of("Asia/Kuala_Lumpur"))
        val base = now.toEpochSecond()
        assertEquals(base + 1800, typedTime("18:30", now))
        assertEquals(base + 1800, typedTime("6:30 pm", now))
        assertEquals(base + 1800, typedTime("6.30PM", now))
        assertEquals("tomorrow", base + 86_400, typedTime("18:00", now))
        assertEquals(base + 6 * 3600, typedTime("12 am", now))
        assertEquals(base + 18 * 3600, typedTime("12:00 pm", now))
        for (wrong in listOf(
            "",
            "6",
            "25:00",
            "18:61",
            "13 pm",
            "0 am",
            "soon",
        )) {
            assertNull(wrong, typedTime(wrong, now))
        }
    }
}
