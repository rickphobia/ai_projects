package com.rickphobia.ricknotes.viewer

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PageToAskTest {
    @Test
    fun `draws with shown pages without opening a second instance`() {
        val expected = byteArrayOf(1, 2, 3)
        var opened = false
        var closed = false

        val result =
            drawWithOwnOnClose(
                shown = "shown",
                openOwn = {
                    opened = true
                    "own"
                },
                closeOwn = { closed = true },
                draw = { source ->
                    assertEquals("shown", source)
                    expected
                },
            )

        assertArrayEquals(expected, result)
        assertFalse("must not reopen while shown is open", opened)
        assertFalse("must not close shown", closed)
    }

    @Test
    fun `opens and closes own pages when shown is closed`() {
        val expected = byteArrayOf(4, 5, 6)
        val events = mutableListOf<String>()

        val result =
            drawWithOwnOnClose(
                shown = "shown",
                openOwn = {
                    events.add("open")
                    "own"
                },
                closeOwn = { events.add("close:$it") },
                draw = { source ->
                    events.add("draw:$source")
                    if (source == "shown") throw PdfPagesClosedException("Week 1.pdf")
                    expected
                },
            )

        assertArrayEquals(expected, result)
        assertEquals(listOf("draw:shown", "open", "draw:own", "close:own"), events)
    }

    @Test
    fun `closes own pages even when drawing from own fails`() {
        val events = mutableListOf<String>()
        val failure = PageRenderException("Week 1.pdf", 0, IllegalStateException("corrupt"))

        try {
            drawWithOwnOnClose(
                shown = "shown",
                openOwn = {
                    events.add("open")
                    "own"
                },
                closeOwn = { events.add("close:$it") },
                draw = { source ->
                    if (source == "shown") throw PdfPagesClosedException("Week 1.pdf")
                    throw failure
                },
            )
            fail("expected PageRenderException")
        } catch (e: PageRenderException) {
            assertTrue(e === failure)
        }
        assertEquals(listOf("open", "close:own"), events)
    }

    @Test
    fun `does not reopen when shown fails for a reason other than being closed`() {
        var opened = false
        var closed = false
        val failure = PageRenderException("Week 1.pdf", 0, IllegalStateException("bad page"))

        try {
            drawWithOwnOnClose(
                shown = "shown",
                openOwn = {
                    opened = true
                    "own"
                },
                closeOwn = { closed = true },
                draw = { throw failure },
            )
            fail("expected PageRenderException")
        } catch (e: PageRenderException) {
            assertTrue(e === failure)
        }
        assertFalse(opened)
        assertFalse(closed)
    }
}
