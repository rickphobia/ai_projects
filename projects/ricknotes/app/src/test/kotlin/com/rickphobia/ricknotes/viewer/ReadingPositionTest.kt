package com.rickphobia.ricknotes.viewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadingPositionTest {
    @Test
    fun `a saved position reads back the same`() {
        val position = ReadingPosition(pageIndex = 41, zoom = 2.5f)

        assertEquals(position, ReadingPosition.decode(position.encode()))
    }

    @Test
    fun `an unreadable saved position is ignored`() {
        assertNull(ReadingPosition.decode("page 4"))
        assertNull(ReadingPosition.decode("4;"))
        assertNull(ReadingPosition.decode("-1;2.0"))
    }

    @Test
    fun `a position past the end of a shortened PDF goes to its last page`() {
        assertEquals(ReadingPosition(9, 2f), ReadingPosition(pageIndex = 60, zoom = 2f).fitTo(pageCount = 10))
    }

    @Test
    fun `a position past the end of a Notebook goes to its first page`() {
        assertEquals(ReadingPosition(0, 2f), ReadingPosition(60, 2f).fitTo(pageCount = 10, notebook = true))
        assertEquals(ReadingPosition(9, 2f), ReadingPosition(9, 2f).fitTo(pageCount = 10, notebook = true))
    }

    @Test
    fun `with no pages at all a position goes to the start instead of throwing`() {
        assertEquals(ReadingPosition(0, 2f), ReadingPosition(3, 2f).fitTo(pageCount = 0))
        assertEquals(ReadingPosition(0, 2f), ReadingPosition(3, 2f).fitTo(pageCount = 0, notebook = true))
    }

    @Test
    fun `a saved zoom outside the limits is brought inside them`() {
        assertEquals(ReadingPosition(3, ZoomLimits.MAX), ReadingPosition(3, zoom = 99f).fitTo(pageCount = 10))
    }

    @Test
    fun `a Document left at half size reopens there`() {
        val saved = ReadingPosition(3, zoom = 0.5f).encode()

        assertEquals(ReadingPosition(3, 0.5f), ReadingPosition.decode(saved)?.fitTo(pageCount = 10))
    }
}
