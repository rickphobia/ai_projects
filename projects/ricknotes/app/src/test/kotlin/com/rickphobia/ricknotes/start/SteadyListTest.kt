package com.rickphobia.ricknotes.start

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The lists of the Start window neither change nor move under a finger. */
internal class SteadyListTest : StartWindowTestCase() {
    @Test
    fun `the kept list shows at once, and the new one only when nothing touches the window`() {
        open()
        window.close()
        ids = listOf("1", "2", "3")
        window.open()
        assertEquals(listOf("1", "2"), shown())
        window.steady.touched(true)
        runAll()
        assertEquals("not under his finger", listOf("1", "2"), shown())
        assertTrue(window.steady.takesTaps)
        window.steady.touched(false)
        assertEquals(listOf("1", "2", "3"), shown())
        assertFalse("it has just changed", window.steady.takesTaps)
        now += SteadyList.SETTLED_AFTER_MS
        assertTrue(window.steady.takesTaps)
    }

    @Test
    fun `his course comes first once it is known, but never under his finger`() {
        courseOf["2"] = "a/y"
        open()
        window.steady.touched(true)
        window.steady.startWith("a/y")
        assertEquals("not under his finger", listOf("1", "2"), shown())
        assertTrue(window.steady.takesTaps)
        ids = listOf("1", "2", "3")
        window.steady.touched(false)
        assertEquals(listOf("2", "1"), shown())
        assertFalse("it has just changed", window.steady.takesTaps)
        now += SteadyList.SETTLED_AFTER_MS

        window.open()
        assertEquals("the same order at the next opening", listOf("2", "1"), shown())
        window.steady.startWith("a/y")
        assertTrue("nothing moved", window.steady.takesTaps)
        runAll()
        assertEquals("a new list too", listOf("2", "1", "3"), shown())
    }

    @Test
    fun `a window that closed under a finger shows a new list at its next opening`() {
        open()
        window.steady.touched(true)
        window.close()
        ids = listOf("1", "2", "3")
        open()
        assertEquals(listOf("1", "2", "3"), shown())
    }
}
